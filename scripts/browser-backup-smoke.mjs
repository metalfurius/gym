#!/usr/bin/env node
import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import process from 'node:process';
import { fileURLToPath } from 'node:url';
import { execFile, execFileSync } from 'node:child_process';
import { promisify } from 'node:util';
import { browserEvidenceDirectory } from './browser-fixture-runner.mjs';
import { openSmokeBrowser, removeSmokeProfile, waitForSmoke } from './browser-smoke-driver.mjs';
import { backupFixtureDocuments } from '../tests/fixtures/backup-rest-fixture.js';

const ROOT = fileURLToPath(new URL('..', import.meta.url));
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
const output = browserEvidenceDirectory('backup');
const fixtureBootstrap = `<script type="importmap">{"imports":{
"https://www.gstatic.com/firebasejs/11.6.1/firebase-app.js":"/tests/mocks/firebase-app.js",
"https://www.gstatic.com/firebasejs/11.6.1/firebase-auth.js":"/tests/mocks/firebase-auth.js",
"https://www.gstatic.com/firebasejs/11.6.1/firebase-firestore.js":"/tests/mocks/firebase-firestore.js"}}</script>
<script>
window.Chart = class { destroy() {} };
window.confirm = () => true; window.alert = () => {};
Object.defineProperty(navigator, 'serviceWorker', { value: { register: async () => ({ scope: '/' }) } });
const realFetch = window.fetch.bind(window);
window.fetch = (input, options) => {
    const url = new URL(input, location);
    if (url.origin === 'https://firestore.googleapis.com') return realFetch('/fixture-rest' + url.pathname + url.search, options);
    if (url.origin !== location.origin) throw new Error('External network blocked by synthetic backup fixture');
    return realFetch(input, options);
};
</script>`;
const fixtureControls = `<script type="module">
import { getCurrentUser, setCurrentUser } from '/js/utils/auth-state.js';
import { beginAccountSession } from '/js/utils/account-scope.js';
import { setLanguage } from '/js/i18n.js';
import { offlineManager } from '/js/utils/offline-manager.js';
let syntheticOwnPendingId;
window.backupFixture = {
    token() { getCurrentUser().getIdToken = async () => 'synthetic-request-only'; },
    language: setLanguage,
    account(uid) { setCurrentUser({ uid, getIdToken: async () => 'synthetic-request-only' }); beginAccountSession(uid); },
    async pending() {
        syntheticOwnPendingId = offlineManager.queueOperation(null, 'Synthetic pending own-account observation',
            { descriptor: { type: 'backup.fixture-pending', payload: { userId: getCurrentUser().uid, privatePending: 'excluded' } } });
        offlineManager.queueOperation(null, 'Synthetic prior foreign-account observation',
            { descriptor: { type: 'backup.fixture-pending', payload: { userId: 'foreign-owner', privatePending: 'foreign' } } });
        await offlineManager.persistQueue();
    },
    async removeSyntheticPending() {
        await offlineManager.acknowledgeOperation(syntheticOwnPendingId);
    },
};
</script>`;

async function run() {
    await fs.mkdir(output, { recursive: true });
    const evidence = { status: 'running', startedAt: new Date().toISOString(), syntheticDataOnly: true,
        backend: 'loopback REST fixture; Firebase SDK mocks; no live Firebase account', nodeVersion: process.version,
        platform: process.platform, negativeCase: process.env.BACKUP_SMOKE_NEGATIVE_CASE || null,
        checkoutSha: execFileSync('git', ['rev-parse', 'HEAD'], { cwd: ROOT, encoding: 'utf8', timeout: 5_000 }).trim(),
        requests: [], downloads: [] };
    const trace = [];
    const downloadEvents = [];
    const controller = new AbortController();
    const deadline = setTimeout(() => controller.abort(new Error('Backup browser exceeded its 120-second deadline')), 120_000);
    let browser; let profile; let failure; let mode = 'normal';
    const server = createServer(async (request, response) => {
        try {
            const url = new URL(request.url, 'http://fixture');
            if (url.pathname.startsWith('/fixture-rest/')) {
                const segments = url.pathname.split('/'); const uid = decodeURIComponent(segments[segments.indexOf('users') + 1]);
                const collection = segments.at(-1); const pageToken = url.searchParams.get('pageToken');
                assert.equal(request.headers.authorization, 'Bearer synthetic-request-only');
                assert.ok(['mock-user-1', 'mock-user-2'].includes(uid));
                const observation = { uid, collection, pageToken, at: new Date().toISOString(), mode, returnedDocuments: 0 };
                evidence.requests.push(observation);
                if (mode === 'hold') { response.once('close', () => { observation.closedAt = new Date().toISOString(); }); return; }
                if (mode === 'failure' && pageToken) { observation.status = 503; response.writeHead(503).end(); return; }
                if (collection === 'user_preferences') { observation.status = 404; response.writeHead(404).end(); return; }
                let all = backupFixtureDocuments(uid, collection, uid === 'mock-user-2' ? 0 : collection === 'routines' ? 103 : 205);
                all = all.map(document => ({ ...document, name: document.name.replace('projects/backup-fixture/', 'projects/gymm-178fb/') }));
                if (process.env.BACKUP_SMOKE_NEGATIVE_CASE === 'missing-record' && collection === 'sesiones_entrenamiento') all = all.slice(1);
                const offset = Number(pageToken || 0); const end = offset + Number(url.searchParams.get('pageSize'));
                const documents = all.slice(offset, end); observation.returnedDocuments = documents.length; observation.status = 200;
                response.writeHead(200, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' });
                // Native JSON.stringify collapses -0. Emit the independent
                // fixture's raw REST numeric literal so the browser must parse
                // and preserve it before the backup's decimal-string encoding.
                response.end(JSON.stringify({ documents, ...(end < all.length ? { nextPageToken: String(end) } : {}) })
                    .replaceAll('"negativeZero":{"doubleValue":0}', '"negativeZero":{"doubleValue":-0}'));
                return;
            }
            const localPath = path.resolve(ROOT, `.${url.pathname === '/' ? '/index.html' : url.pathname}`);
            if (!localPath.startsWith(`${path.resolve(ROOT)}${path.sep}`)) { response.writeHead(403).end(); return; }
            let body = await fs.readFile(localPath);
            const extension = path.extname(localPath);
            if (extension === '.html') {
                body = Buffer.from(String(body).replace(/<link\b[^>]*href="https:[^>]*>/g, '')
                    .replace(/<script\b[^>]*src="https:[^>]*><\/script>/g, '')
                    .replace('</head>', `${fixtureBootstrap}</head>`).replace('</body>', `${fixtureControls}</body>`));
            }
            response.writeHead(200, { 'Content-Type': ({ '.html': 'text/html', '.js': 'application/javascript', '.css': 'text/css', '.json': 'application/json' })[extension] || 'application/octet-stream',
                'Cache-Control': 'no-store', 'Content-Security-Policy': "default-src 'self' data: blob:; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; connect-src 'self'" });
            response.end(body);
        } catch (error) { response.writeHead(error.code === 'ENOENT' ? 404 : 500).end(error.message); }
    });
    const capture = async name => {
        await browser.client.evaluate(`document.getElementById('backup-export-section')?.scrollIntoView({block:'end'})`);
        const shot = await browser.client.send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false });
        await fs.writeFile(path.join(output, `${name}.png`), Buffer.from(shot.data, 'base64'));
    };
    try {
        await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
        const url = `http://127.0.0.1:${server.address().port}/`;
        profile = await fs.mkdtemp(path.join(os.tmpdir(), 'gym-smoke-backup-'));
        browser = await openSmokeBrowser('chromium', url, profile, event => {
            if (event.method.startsWith('Browser.download')) downloadEvents.push(event);
            trace.push(JSON.parse(JSON.stringify(event, (key, value) => /authorization|cookie/i.test(key) ? '[redacted]' : value)));
        }, controller.signal);
        evidence.browserVersion = browser.version;
        const client = browser.client;
        const wait = expression => waitForSmoke(client, expression, controller.signal);
        const key = async (name, code, modifiers = 0) => {
            const windowsVirtualKeyCode = name === 'Enter' ? 13 : name === 'Escape' ? 27 : 9;
            await client.send('Input.dispatchKeyEvent', { type: 'keyDown', key: name, code, windowsVirtualKeyCode,
                modifiers, ...(name === 'Enter' ? { text: '\r', unmodifiedText: '\r' } : {}) });
            await client.send('Input.dispatchKeyEvent', { type: 'keyUp', key: name, code, windowsVirtualKeyCode, modifiers });
        };
        await client.send('Page.bringToFront');
        await wait('!!window.backupFixture && !document.getElementById("backup-export-section").hidden');
        await client.evaluate(`document.getElementById('auth-email').value = 'browser-backup@example.invalid';
            document.getElementById('auth-password').value = 'synthetic-password'; document.getElementById('signup-email-btn').focus();`);
        await key('Enter', 'Enter');
        await wait('!document.getElementById("dashboard-view").classList.contains("hidden")');
        await client.evaluate(`(async () => { backupFixture.token(); await backupFixture.pending(); document.getElementById('settings-btn').focus(); })()`);
        await key('Enter', 'Enter');
        await wait('document.getElementById("settings-modal").style.display === "block"');
        const downloads = path.join(output, 'downloads'); await fs.mkdir(downloads, { recursive: true });
        await client.send('Browser.setDownloadBehavior', { behavior: 'allowAndName', downloadPath: downloads, eventsEnabled: true });
        const prepareKeyboard = async () => {
            await client.evaluate(`document.getElementById('backup-source').focus()`);
            await key('Tab', 'Tab');
            assert.equal(await client.evaluate('document.activeElement.id'), 'backup-prepare');
            await key('Enter', 'Enter');
        };
        const downloadKeyboard = async source => {
            const previousEvents = downloadEvents.length;
            assert.equal(await client.evaluate('document.activeElement.id'), 'backup-status');
            await key('Tab', 'Tab', 8);
            assert.equal(await client.evaluate('document.activeElement.id'), 'backup-download');
            await key('Enter', 'Enter');
            const end = Date.now() + 10_000; let started;
            while (Date.now() < end) {
                controller.signal.throwIfAborted();
                started = downloadEvents.slice(previousEvents).find(event => event.method === 'Browser.downloadWillBegin')?.params;
                if (started && downloadEvents.some(event => event.method === 'Browser.downloadProgress'
                    && event.params.guid === started.guid && event.params.state === 'completed')) break;
                await sleep(25);
            }
            assert.ok(started && downloadEvents.some(event => event.params.guid === started.guid && event.params.state === 'completed'), 'actual Blob download did not complete');
            assert.match(started.guid, /^[a-f\d-]+$/i);
            assert.match(started.suggestedFilename, /^gym-backup-(?:cloud|local-only)-\d{4}-\d{2}-\d{2}\.json$/);
            assert.ok(started.suggestedFilename.startsWith(`gym-backup-${source}-`));
            const file = `${evidence.downloads.length + 1}-${started.suggestedFilename}`;
            await fs.copyFile(path.join(downloads, started.guid), path.join(downloads, file));
            const text = await fs.readFile(path.join(downloads, file), 'utf8');
            assert.doesNotMatch(text, /synthetic-request-only|privatePending|foreign-owner|refreshToken/);
            const result = JSON.parse(text); assert.equal(result.source, source);
            evidence.downloads.push({ file, source: result.source, complete: result.complete,
                counts: Object.fromEntries(Object.entries(result.collections).map(([name, value]) => [name, value.count])) });
            return result;
        };
        await prepareKeyboard();
        await wait('!document.getElementById("backup-download").hidden');
        await capture('complete-es');
        const cloud = await downloadKeyboard('cloud');
        assert.equal(cloud.complete, true); assert.equal(cloud.consistency.atomicSnapshot, false); assert.equal(cloud.consistency.passes, 2);
        assert.equal(cloud.collections.sesiones_entrenamiento.count, 205); assert.equal(cloud.collections.routines.count, 103);
        const expectedIds = [...Array.from({ length: 204 }, (_, i) => `id-${String(i + 1).padStart(4, '0')}`), 'literal%2F-ñ'];
        assert.deepEqual(cloud.collections.sesiones_entrenamiento.records.map(record => record.id), expectedIds);
        assert.equal(evidence.requests.length, 12);
        evidence.cloudReadTelemetry = { requests: 12,
            returnedSessionDocuments: evidence.requests.filter(request => request.collection === 'sesiones_entrenamiento').reduce((sum, request) => sum + request.returnedDocuments, 0),
            returnedRoutineDocuments: evidence.requests.filter(request => request.collection === 'routines').reduce((sum, request) => sum + request.returnedDocuments, 0),
            missingPreferenceGets: evidence.requests.filter(request => request.collection === 'user_preferences' && request.status === 404).length,
            source: 'synthetic HTTP request/returned-document counts, not a Firebase billing measurement' };
        assert.equal(evidence.cloudReadTelemetry.returnedSessionDocuments, 410);
        assert.equal(evidence.cloudReadTelemetry.returnedRoutineDocuments, 206);
        assert.equal(cloud.consistency.observations.length, 2);
        assert.equal(cloud.consistency.observations[0].fingerprintSha256, cloud.consistency.observations[1].fingerprintSha256);
        const fields = cloud.collections.sesiones_entrenamiento.records.at(-1).fields;
        assert.deepEqual(fields.nan, { doubleValue: 'NaN' }); assert.deepEqual(fields.negativeInfinity, { doubleValue: '-Infinity' });
        assert.deepEqual(fields.negativeZero, { doubleValue: '-0' }); assert.deepEqual(fields.maxInt, { integerValue: '9223372036854775807' });
        assert.deepEqual(fields.fecha, { timestampValue: '2026-11-01T10:11:12.123456789Z' });
        await client.evaluate(`backupFixture.language('en', {persist:false, apply:true}); document.getElementById('backup-status').focus()`);
        assert.match(await client.evaluate('document.getElementById("backup-status").textContent'), /Complete observed/);
        await capture('complete-en');
        await client.send('Network.emulateNetworkConditions', { offline: true, latency: 0, downloadThroughput: -1, uploadThroughput: -1 });
        await wait('document.getElementById("backup-source").value === "local-only"');
        await prepareKeyboard(); await wait('!document.getElementById("backup-download").hidden');
        assert.match(await client.evaluate('document.getElementById("backup-status").textContent'), /Incomplete local/);
        await capture('local-only-en');
        const local = await downloadKeyboard('local-only'); assert.equal(local.complete, false);
        assert.equal(local.collections.routines.dataAsOf, cloud.exportedAt); assert.equal(evidence.requests.length, 12);
        await client.evaluate('backupFixture.removeSyntheticPending()');
        await client.send('Network.emulateNetworkConditions', { offline: false, latency: 0, downloadThroughput: -1, uploadThroughput: -1 });
        await client.evaluate(`document.getElementById('backup-source').value='cloud'; document.getElementById('backup-source').dispatchEvent(new Event('change'));`);
        const holdRequest = async () => {
            const previous = evidence.requests.length;
            mode = 'hold'; await prepareKeyboard();
            const end = Date.now() + 5_000;
            while (!evidence.requests.slice(previous).some(request => request.mode === 'hold')) {
                controller.signal.throwIfAborted(); assert.ok(Date.now() < end, 'held REST request never reached the server'); await sleep(25);
            }
        };
        await holdRequest();
        await key('Escape', 'Escape');
        assert.equal(await client.evaluate('document.activeElement.id'), 'backup-prepare');
        assert.equal(await client.evaluate('document.getElementById("backup-download").hidden'), true);
        await capture('cancel-en');
        mode = 'failure'; await prepareKeyboard(); await wait('document.getElementById("backup-status").textContent.includes("503")');
        assert.equal(await client.evaluate('document.activeElement.id'), 'backup-prepare'); await capture('failure-en');
        await holdRequest();
        await client.evaluate(`backupFixture.account('mock-user-2'); backupFixture.account('mock-user-1')`);
        assert.equal(await client.evaluate('document.getElementById("backup-download").hidden'), true);
        assert.equal(await client.evaluate('document.getElementById("backup-summary").hidden'), true);
        mode = 'normal'; await client.evaluate(`backupFixture.account('mock-user-2')`);
        await prepareKeyboard(); await wait('!document.getElementById("backup-download").hidden');
        const empty = await downloadKeyboard('cloud');
        assert.equal(empty.owner.uid, 'mock-user-2'); assert.equal(empty.complete, true);
        assert.equal(empty.collections.sesiones_entrenamiento.count, 0); assert.equal(empty.collections.routines.count, 0);
        assert.equal(empty.collections.user_preferences.exists, false); await capture('empty-en');
        await client.send('Emulation.setDeviceMetricsOverride', { width: 390, height: 844, deviceScaleFactor: 1, mobile: true });
        await wait('document.querySelectorAll("#notification-container .notification").length === 0');
        assert.equal(await client.evaluate(`(() => { const section=document.getElementById('backup-export-section'); return section.scrollWidth <= section.clientWidth; })()`), true);
        await capture('empty-en-mobile-viewport');
        await client.evaluate(`backupFixture.account('mock-user-1')`);
        assert.equal(await client.evaluate('document.getElementById("backup-download").hidden'), true);
        evidence.keyboard = { prepare: 'Tab + Enter', download: 'Shift+Tab + Enter', cancellation: 'Escape', focusAssertions: true };
        evidence.offline = { actualNetworkOffline: true, noExtraRestRequests: true, originalAsOfRetained: true };
        evidence.auth = { inFlightABARejected: true, completedAccountChangeCleared: true, emptyOwner: 'mock-user-2' };
    } catch (error) {
        failure = error; evidence.error = error.stack || error.message;
        if (error.browserDiagnostics) evidence.browserProcess = error.browserDiagnostics;
        if (browser) {
            try { evidence.failurePage = await browser.client.evaluate('({url:location.href,text:document.body.innerText})'); await capture('failure'); }
            catch (captureError) { evidence.captureError = captureError.message; }
        }
    } finally {
        try { if (browser) await browser.owner.close(); else if (profile) await removeSmokeProfile(profile); }
        catch (error) { failure ||= error; evidence.cleanupError = error.message; }
        server.closeAllConnections(); await new Promise(resolve => server.close(resolve));
        clearTimeout(deadline); if (controller.signal.aborted) failure ||= controller.signal.reason;
        evidence.status = failure ? 'failed' : 'passed'; evidence.completedAt = new Date().toISOString();
        await fs.writeFile(path.join(output, 'trace.json'), `${JSON.stringify(trace, null, 2)}\n`);
        await fs.writeFile(path.join(output, 'evidence.json'), `${JSON.stringify(evidence, null, 2)}\n`);
    }
    if (failure) throw failure;
    console.log(`[backup-browser] passed; actual synthetic JSON downloads and artifacts: ${output}`);
}

async function verifyNegative() {
    const directory = path.join(output, 'negative');
    let exitCode = 0;
    try {
        await promisify(execFile)(process.execPath, [fileURLToPath(import.meta.url)], { cwd: ROOT,
            env: { ...process.env, BACKUP_SMOKE_NEGATIVE_CASE: 'missing-record', BROWSER_SMOKE_EVIDENCE_DIR: directory }, timeout: 150_000 });
    } catch (error) { exitCode = error.code; }
    assert.equal(exitCode, 1, 'real negative backup runner must fail with exit 1');
    const evidence = JSON.parse(await fs.readFile(path.join(directory, 'evidence.json'), 'utf8'));
    assert.equal(evidence.status, 'failed'); assert.match(evidence.error, /204 !== 205/);
    await fs.access(path.join(directory, 'failure.png')); await fs.access(path.join(directory, 'trace.json'));
    console.log('[backup-browser-negative] real runner exit 1 and failed JSON/PNG/trace confirmed');
}
(process.argv.includes('--verify-negative') ? verifyNegative() : run()).catch(error => {
    console.error(`[backup-browser] ${error.stack || error.message}`); process.exitCode = 1;
});
