#!/usr/bin/env node
// Local native-input regression only. This fixture deliberately has no Firebase
// SDK, account, token, network proxy, or connection to the paired live runner.
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import path from 'node:path';
import { createServer } from 'node:http';
import { fileURLToPath } from 'node:url';
import { EditorBrowser } from './live-editor-qa-browser.mjs';
import { fixturePlan, hash, safeRaw, PRIMARY_UID } from './live-editor-qa-protocol.mjs';
import { calendarFixture, redactor } from './live-sync-qa-protocol.mjs';
import { createQaArtifacts } from './live-sync-qa-artifacts.mjs';

const ROOT = fileURLToPath(new URL('../', import.meta.url));
const runId = 'f4131e8e-85d8-49b2-9912-d6719e4986eb';
const negative = process.argv[2] === '--negative-corrupt-copy';
assert(process.argv.length <= 2 || (process.argv.length === 3 && negative), 'EDITOR_DRIVER_FIXED_ARGUMENT_REQUIRED');
const plan = fixturePlan(runId, calendarFixture());
const document = safeRaw({
    ...plan.seeds[3],
    updateTime: '2026-11-28T12:00:00.123456Z',
    createTime: '2026-11-28T12:00:00.123456Z',
});
const artifacts = createQaArtifacts({ output: process.env.GYM_EDITOR_DRIVER_OUTPUT, checkoutRoot: ROOT });
const trace = [],
    images = [],
    results = [],
    errors = [];
const signal = AbortSignal.timeout(90_000);
let server, browser, failure;
const startedAt = new Date().toISOString();
try {
    const html = await fs.readFile(new URL('../index.html', import.meta.url), 'utf8');
    const modal = html.match(/<dialog id="saved-workout-editor"[\s\S]*?<\/dialog>/)?.[0];
    assert(modal, 'EDITOR_DRIVER_REAL_DIALOG_REQUIRED');
    const release = JSON.parse(await fs.readFile(new URL('../release.json', import.meta.url), 'utf8'));
    const files = new Map();
    for (const name of Object.keys(release.assets).filter(name => /^(?:js\/.*\.js|css\/.*\.css)$/.test(name))) {
        files.set('/gym/' + name, await fs.readFile(path.join(ROOT, name)));
    }
    const fixture = `<!doctype html><html lang="es"><head><meta charset="utf-8">
        <link rel="stylesheet" href="/gym/css/components/buttons.css">
        <link rel="stylesheet" href="/gym/css/components/saved-workout-editor.css">
        </head><body><span id="login-email-btn" hidden></span>
        <button id="fixture-open" data-action="edit-session">Open owned synthetic workout</button>${modal}
        <script type="module">
        import {initSavedWorkoutEditor} from './js/modules/saved-workout-editor.js';
        import {decodeEditDocument,projectEdit} from './js/utils/saved-workout-wire.js';
        import {setLanguage} from './js/i18n.js';
        const baseline=decodeEditDocument(${JSON.stringify(document)});
        globalThis.fixtureSaves=0;
        const service={scope:()=>({uid:${JSON.stringify(PRIMARY_UID)}}),
            open:async()=>({baseline}),projectDraft:projectEdit,
            save:async()=>{fixtureSaves++;throw Error('EDITOR_DRIVER_SAVE_MUST_NOT_RUN')}};
        const ui=initSavedWorkoutEditor({service,getOwnerKey:()=>${JSON.stringify(PRIMARY_UID + ':fixture')},subscribeAuth:()=>()=>{}});
        document.getElementById('fixture-open').addEventListener('click',()=>ui.open(${JSON.stringify(plan.mainId)}));
        globalThis.fixtureLanguage=language=>setLanguage(language,{persist:false,apply:true});
        fixtureLanguage('es');
        ${negative ? "document.querySelector('[data-edit-copy]').addEventListener('click',()=>{const e=document.querySelector('[data-edit-draft]');e.value=JSON.stringify({corruptedFixture:true});e.select();});" : ''}
        globalThis.fixtureReady=true;
        </script></body></html>`;
    server = createServer((request, response) => {
        if (request.method !== 'GET') return response.writeHead(405).end();
        const pathname = new URL(request.url, 'http://127.0.0.1').pathname;
        const body = pathname === '/gym/' ? fixture : files.get(pathname);
        if (!body) return response.writeHead(404).end();
        response.writeHead(200, {
            'Content-Type': pathname.endsWith('.js')
                ? 'application/javascript'
                : pathname.endsWith('.css')
                    ? 'text/css'
                    : 'text/html',
            'Cache-Control': 'no-store',
            'Content-Security-Policy':
                "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self'; connect-src 'none'; img-src data:",
        });
        response.end(body);
    });
    await new Promise((resolve, reject) => {
        server.once('error', reject);
        server.listen(0, '127.0.0.1', resolve);
    });
    browser = new EditorBrowser({
        url: `http://127.0.0.1:${server.address().port}/gym/`,
        candidate: {},
        clean: redactor(),
        signal,
        trace,
        role: 'A',
    });
    browser.runId = runId;
    await browser.initialize();
    await browser.start();
    await browser.waitPage('globalThis.fixtureReady===true', 'real-editor-fixture-ready');
    // Only this fixture supplies a local read boundary. The live runner always
    // uses the inherited owner/history/REST path, with no fixture entry point.
    browser.open = async id => {
        assert.equal(id, plan.mainId);
        await browser.press('#fixture-open');
        await browser.waitPage(
            'document.querySelector("#saved-workout-editor").open&&document.querySelector("#saved-workout-editor form").getAttribute("aria-busy")==="false"',
            'fixture-editor-open'
        );
    };
    for (const [language, role] of [
        ['es', 'A'],
        ['en', 'B'],
    ]) {
        browser.role = role;
        await browser.client.evaluate(`fixtureLanguage(${JSON.stringify(language)})`);
        results.push(await browser.keyboardValidation(plan.mainId));
        await browser.open(plan.mainId);
        const copied = await browser.copy();
        assert(copied.nativeClipboardVerified && copied.selected, 'EDITOR_DRIVER_NATIVE_COPY_NOT_PROVEN');
        assert.equal(hash(copied.value), hash(document), 'EDITOR_DRIVER_COPIED_RAW_MISMATCH');
        assert.equal(copied.value.fields.unknown.mapValue.fields.negativeZero.doubleValue, '-0');
        images.push(await browser.captureDialog(language + '-native-copy'));
        await browser.closeEditor();
    }
    assert.equal(await browser.client.evaluate('fixtureSaves'), 0, 'EDITOR_DRIVER_INVALID_VALUES_REACHED_SAVE');
} catch (error) {
    failure = error;
}
async function cleanup(name, callback) {
    try {
        await callback();
    } catch (error) {
        errors.push({ name, message: error.message });
    }
}
if (browser) {
    for (const owner of browser.owners) {
        await cleanup('owned-browser-close', async () => {
            await owner.close();
            browser.closedOwners.add(owner);
        });
    }
    for (const connection of browser.connections) await cleanup('owned-protocol-close', () => connection.close());
    if (browser.profile) await cleanup('owned-profile-remove', () => browser.removeProfile());
}
if (server) {
    await cleanup(
        'loopback-fixture-close',
        () =>
            new Promise((resolve, reject) => {
                server.closeAllConnections();
                server.close(error => (error ? reject(error) : resolve()));
            })
    );
}
await cleanup('artifact-identity', () => artifacts.verify());
await cleanup('trace', () =>
    artifacts.write(
        'trace.json',
        JSON.stringify({ scope: 'local component fixture, not live Firebase', trace, images, errors }, null, 2) + '\n'
    )
);
const result = {
    status: failure || errors.length ? 'failed' : 'passed',
    scope: 'local native CDP editor component fixture; no Firebase SDK/account/backend',
    live: false,
    nodeVersion: process.version,
    platform: process.platform,
    browserVersion: browser?.version || null,
    startedAt,
    finishedAt: new Date().toISOString(),
    negative,
    results,
    error: failure?.message || null,
    cleanupErrors: errors,
};
await cleanup('result', () => artifacts.write('result.json', JSON.stringify(result, null, 2) + '\n'));
await cleanup('artifact-handles-close', () => artifacts.close());
if (errors.length) result.status = 'failed';
console.log(
    JSON.stringify({ status: result.status, output: artifacts.output, error: result.error, cleanupErrors: errors })
);
if (result.status !== 'passed') process.exitCode = 1;
