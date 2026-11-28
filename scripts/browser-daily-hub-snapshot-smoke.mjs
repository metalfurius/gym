#!/usr/bin/env node
// Real candidate app modules + native Chromium storage, synthetic SDK only.
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { createServer } from 'node:http';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import process from 'node:process';
import { fileURLToPath } from 'node:url';
import { connectOwnedChromium } from './browser-cdp-target.mjs';
import { spawnOwnedBrowser } from './owned-browser-process.mjs';
import { resolveSmokeBrowser, waitForSmoke } from './browser-smoke-driver.mjs';
import { captureBrowserDiagnostics } from './browser-process-diagnostics.mjs';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const OUTPUT = path.resolve(process.env.DAILY_HUB_BROWSER_EVIDENCE_DIR || path.join(ROOT, 'tmp', 'daily-hub-browser', `${Date.now()}-${process.pid}`));
const OWNER = 'browser-snapshot-A';
const EMPTY_OWNER = 'browser-snapshot-empty';
const FOREIGN_OWNER = 'browser-snapshot-B';
const sha = data => crypto.createHash('sha256').update(data).digest('hex');
const normalized = data => Buffer.from(data.toString('utf8').replace(/\r\n?/g, '\n'));
const assetHash = (file, data) => sha(/\.(?:css|cjs|html|js|json|mjs|svg|txt)$/i.test(file) ? normalized(data) : data);

async function fixtureServer() {
    const assets = new Map();
    const importMap = { imports: {
        'https://www.gstatic.com/firebasejs/11.6.1/firebase-app.js': '/tests/mocks/firebase-app.js',
        'https://www.gstatic.com/firebasejs/11.6.1/firebase-auth.js': '/tests/mocks/firebase-auth.js',
        'https://www.gstatic.com/firebasejs/11.6.1/firebase-firestore.js': '/tests/browser/daily-hub-firestore.js',
    } };
    let worker = await fs.readFile(path.join(ROOT, 'sw.js'), 'utf8');
    const external = [...worker.matchAll(/'(https:\/\/[^']+)'/g)].map(match => match[1]);
    for (const url of external) worker = worker.replaceAll(`'${url}'`, `'./${(importMap.imports[url] || '/tests/browser/daily-hub-chart.js').slice(1)}'`);
    const extra = ['tests/browser/daily-hub-bootstrap.js', 'tests/browser/daily-hub-environment.js',
        'tests/mocks/firebase-state.js', 'tests/mocks/firebase-firestore.js'];
    worker = worker.replace('const urlsToCache = [', `const urlsToCache = [\n${extra.map(file => `    './${file}',`).join('\n')}`);
    const localFiles = [...new Set([...worker.match(/const urlsToCache = \[([\s\S]*?)\];/)[1].matchAll(/'\.\/([^']*)'/g)]
        .map(match => match[1] || 'index.html'))];
    for (const file of localFiles) {
        if (!['release.json', 'tests/browser/daily-hub-chart.js'].includes(file)) assets.set(file, await fs.readFile(path.join(ROOT, file)));
    }
    const appBytes = await fs.readFile(path.join(ROOT, 'js/app.js'));
    assert.equal(sha(assets.get('js/app.js')), sha(appBytes), 'Served app module must be unchanged');
    let html = assets.get('index.html').toString('utf8');
    html = html.replace(/\s*<link\b[^>]*https:\/\/fonts\.[^>]*>/g, '');
    html = html.replace('<head>', `<head>\n<script type="importmap">${JSON.stringify(importMap)}</script>`);
    html = html.replace('src="https://cdn.jsdelivr.net/npm/chart.js@4.4.0/dist/chart.umd.js"', 'src="tests/browser/daily-hub-chart.js"');
    html = html.replace('src="js/app.js"', 'src="tests/browser/daily-hub-bootstrap.js"');
    assets.set('index.html', Buffer.from(html));
    assets.set('tests/browser/daily-hub-chart.js', Buffer.from('globalThis.Chart = class { destroy() {} };'));
    assets.set('sw.js', Buffer.from(worker));
    const release = JSON.parse(await fs.readFile(path.join(ROOT, 'release.json'), 'utf8'));
    release.assets = Object.fromEntries(localFiles.filter(file => file !== 'release.json').map(file => [file, assetHash(file, assets.get(file))]));
    assets.set('release.json', Buffer.from(JSON.stringify(release)));
    const server = createServer((request, response) => {
        const name = decodeURIComponent(new URL(request.url, 'http://127.0.0.1').pathname).slice(1) || 'index.html';
        const asset = assets.get(name);
        if (!asset) { response.writeHead(404); response.end(); return; }
        const type = ({ '.js': 'application/javascript', '.html': 'text/html', '.json': 'application/json', '.css': 'text/css', '.png': 'image/png', '.ico': 'image/x-icon' })[path.extname(name)] || 'application/octet-stream';
        response.writeHead(200, { 'Content-Type': type, 'Cache-Control': 'no-store' }); response.end(asset);
    });
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
    return { server, url: `http://127.0.0.1:${server.address().port}/`, appSha256: sha(normalized(appBytes)),
        snapshotModuleSha256: sha(normalized(await fs.readFile(path.join(ROOT, 'js/utils/daily-hub-snapshot.js')))) };
}

const evidence = { status: 'running', runId: process.env.DAILY_HUB_SMOKE_RUN_ID || crypto.randomUUID(),
    syntheticDataOnly: true, liveBackend: false, physicalDevice: false,
    checkoutSha: execFileSync('git', ['rev-parse', 'HEAD'], { cwd: ROOT, encoding: 'utf8' }).trim(),
    source: 'current checkout plus explicitly recorded working-tree changes; source hashes identify measured modules',
    sourceChanges: execFileSync('git', ['status', '--porcelain', '--', 'js', 'css', 'index.html', 'manifest.json', 'sw.js', 'release.json'],
        { cwd: ROOT, encoding: 'utf8' }).trimEnd().split(/\r?\n/).filter(Boolean),
    fixtureAdaptations: ['Import map replaces only Firebase SDK with repository mocks', 'Chart and fonts isolated from external network',
        'Worker URL list/release hashes include fixture SDK/bootstrap; candidate app and utility module bytes unchanged',
        'Synthetic auth/backend seed is explicitly specified per owned process; Firebase authentication persistence is not tested'],
    storage: 'Native Chromium IndexedDB + localStorage; full owned browser process restart with same isolated profile',
    nodeVersion: process.version, startedAt: new Date().toISOString(), scenarios: [] };
let fixture;
let profile;
let browser;
const trace = [];
const controller = new AbortController();
const deadline = setTimeout(() => controller.abort(new Error('Daily Hub browser gate exceeded its 120-second deadline')), 120_000);
deadline.unref();
const readState = () => browser.client.evaluate('window.dailyHubFixture.state()');
const ready = async () => {
    await waitForSmoke(browser.client, 'window.dailyHubFixture && document.getElementById("daily-hub-snapshot-status").textContent && !document.getElementById("dashboard-view").classList.contains("hidden")', controller.signal);
};
async function record(name) {
    const state = await readState();
    evidence.scenarios.push({ name, state });
    return state;
}
async function screenshot(name) {
    await browser.client.evaluate(`(async () => {
        document.documentElement.style.scrollBehavior = 'auto';
        const panel = document.querySelector('.daily-hub-section');
        if (panel) window.scrollTo({ top: scrollY + panel.getBoundingClientRect().top - 24, behavior: 'instant' });
        await new Promise(resolve => requestAnimationFrame(resolve));
        await new Promise(resolve => requestAnimationFrame(resolve));
    })()`);
    const result = await browser.client.send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false });
    await fs.writeFile(path.join(OUTPUT, `${name}.png`), Buffer.from(result.data, 'base64'));
}
async function launch(offline = false, storageFailure = false, auth = { owner: OWNER, count: 2 }) {
    const executable = await resolveSmokeBrowser('chromium');
    // A retained isolated profile also retains the previous process's endpoint
    // file. Remove only this owned startup file before publishing a new one.
    await fs.rm(path.join(profile, 'DevToolsActivePort'), { force: true });
    const args = ['--headless=new', '--disable-gpu', '--use-angle=swiftshader', '--disable-dev-shm-usage',
        '--disable-extensions', '--no-first-run', '--no-default-browser-check', '--remote-allow-origins=*',
        '--remote-debugging-address=127.0.0.1', '--remote-debugging-port=0', `--user-data-dir=${profile}`, 'about:blank'];
    const owner = spawnOwnedBrowser(executable, args);
    const onEvent = event => {
        if (['Runtime.exceptionThrown', 'Network.loadingFailed', 'BrowserTarget.ready'].includes(event.method)) trace.push(event);
    };
    const diagnostics = captureBrowserDiagnostics(owner, { kind: 'chromium', executable, args, onEvent });
    browser = { owner, diagnostics };
    try {
        Object.assign(browser, await connectOwnedChromium(owner, profile, 'about:blank', onEvent, controller.signal));
        evidence.browserVersion = browser.version;
        evidence.launches ||= [];
        evidence.launches.push({ offline, storageFailure, syntheticAuth: auth });
        await browser.client.send('Page.addScriptToEvaluateOnNewDocument', { source:
            `Object.defineProperty(globalThis,'__dailyHubFixtureAuth',{value:Object.freeze(${JSON.stringify(auth)})});` });
        await browser.client.send('Network.setBlockedURLs', { urls: ['https://*'] });
        await browser.client.send('Emulation.setDeviceMetricsOverride', { width: 1280, height: 900, deviceScaleFactor: 1, mobile: false });
        if (storageFailure) {
            await browser.client.send('Page.addScriptToEvaluateOnNewDocument', { source: `
                indexedDB.open = () => {
                    const request = {};
                    queueMicrotask(() => { request.error = new DOMException('Injected browser storage unavailable', 'UnknownError'); request.onerror?.(); });
                    return request;
                };
            ` });
        }
        if (offline) await network(true);
        await browser.client.send('Page.navigate', { url: fixture.url }); await ready();
        assert.deepEqual((await readState()).startupConfig, auth);
    } catch (error) { throw diagnostics.failure(error); }
}
async function network(offline) {
    await browser.client.send('Network.emulateNetworkConditions', { offline, latency: 0, downloadThroughput: -1, uploadThroughput: -1 });
}
async function closeBrowser() { if (browser) { await browser.owner.close(); browser = null; } }

await fs.mkdir(OUTPUT, { recursive: true });
try {
    fixture = await fixtureServer();
    evidence.appModuleSha256 = fixture.appSha256; evidence.snapshotModuleSha256 = fixture.snapshotModuleSha256;
    profile = await fs.mkdtemp(path.join(os.tmpdir(), 'gym-daily-hub-profile-'));
    await launch();
    await waitForSmoke(browser.client, '!!navigator.serviceWorker.controller', controller.signal);
    let state = await record('fresh-online-nonempty');
    assert.equal(state.monthCount, '2'); assert.equal(state.reads.filter(read => read.weekly).length, 1);
    const copies = await browser.client.evaluate(`window.dailyHubFixture.nativeCopies(${JSON.stringify(OWNER)})`);
    assert.equal(copies.local.sessions.length, 2); assert.deepEqual(copies.local, copies.indexedDb);
    evidence.nativeDurableCopies = { owner: OWNER, identical: true, sessions: copies.local.sessions.length, fetchedAtIso: copies.local.fetchedAtIso };
    const freshReadCount = state.reads.filter(read => read.weekly || read.latest).length;
    await browser.client.evaluate('(async () => { for (let index = 0; index < 3; index++) await window.dailyHubFixture.refresh(); })()');
    state = await record('fresh-repeated-presentation'); assert.equal(state.reads.filter(read => read.weekly || read.latest).length, freshReadCount);
    await browser.client.send('Emulation.setDeviceMetricsOverride', { width: 390, height: 844, deviceScaleFactor: 1, mobile: true });
    evidence.mobileLayout = await browser.client.evaluate(`(async () => {
        const button = document.getElementById('daily-hub-refresh-btn'); button.scrollIntoView({ behavior: 'instant', block: 'center' });
        await new Promise(resolve => requestAnimationFrame(resolve));
        const rect = button.getBoundingClientRect();
        return { viewport: innerWidth, documentWidth: document.documentElement.scrollWidth,
            buttonLeft: rect.left, buttonRight: rect.right, buttonText: button.textContent.trim(), disabled: button.disabled };
    })()`);
    assert.ok(evidence.mobileLayout.documentWidth <= evidence.mobileLayout.viewport + 1);
    assert.ok(evidence.mobileLayout.buttonLeft >= 0 && evidence.mobileLayout.buttonRight <= evidence.mobileLayout.viewport);
    assert.equal(evidence.mobileLayout.disabled, false);
    await screenshot('fresh-mobile-390');
    await browser.client.send('Emulation.setDeviceMetricsOverride', { width: 1280, height: 900, deviceScaleFactor: 1, mobile: false });
    await browser.client.send('Page.reload'); await ready();
    state = await record('online-reload'); assert.equal(state.monthCount, '2'); assert.equal(state.reads.filter(read => read.weekly).length, 1);
    const staleTimestamp = await browser.client.evaluate(`(async () => {
        const value = await window.dailyHubFixture.snapshot(${JSON.stringify(OWNER)});
        value.fetchedAtIso = new Date(Date.now() - 61_000).toISOString();
        await window.dailyHubFixture.putSnapshot(${JSON.stringify(OWNER)}, value);
        window.dailyHubFixture.configureNextStart(${JSON.stringify(OWNER)}, 3);
        return value.fetchedAtIso;
    })()`);
    await screenshot('fresh-online');
    await closeBrowser();
    await launch(true, false, { owner: OWNER, count: 3 });
    state = await record('stale-offline-full-process-restart');
    assert.equal(state.online, false); assert.equal(state.monthCount, '2'); assert.equal(state.fetchedAt, staleTimestamp);
    assert.equal(state.reads.length, 0); assert.equal(state.limited, true); assert.match(state.status, /Sin conexión|Offline/);
    assert.equal(state.preferences.weeklyOutcomesByWeek, undefined, 'Cached snapshot cannot freeze outcomes');
    await screenshot('stale-offline-restart');
    await network(false);
    // CDP emits the actual online event; do not dispatch a second synthetic one.
    await waitForSmoke(browser.client, 'window.dailyHubFixture.state().monthCount === "3"', controller.signal);
    state = await record('reconnect-current-data');
    assert.equal(state.reads.filter(read => read.weekly).length, 1); assert.notEqual(state.fetchedAt, staleTimestamp);
    await network(true);
    await browser.client.evaluate(`window.dailyHubFixture.auth(${JSON.stringify(FOREIGN_OWNER)}, 0)`);
    state = await record('offline-another-owner');
    assert.equal(state.monthCount, '0'); assert.equal(state.fetchedAt, '');
    assert.match(state.status, /resumen guardado|saved summary/i);
    await browser.client.evaluate(`(async () => {
        const foreign = await window.dailyHubFixture.snapshot(${JSON.stringify(OWNER)});
        await window.dailyHubFixture.putSnapshot(${JSON.stringify(FOREIGN_OWNER)}, foreign);
        await window.dailyHubFixture.auth(${JSON.stringify(FOREIGN_OWNER)}, 0);
    })()`);
    state = await record('offline-foreign-entry-rejected'); assert.equal(state.monthCount, '0'); assert.equal(state.fetchedAt, '');
    await browser.client.evaluate(`(async () => {
        const corrupt = await window.dailyHubFixture.snapshot(${JSON.stringify(OWNER)});
        corrupt.schemaVersion = 999;
        await window.dailyHubFixture.putSnapshot(${JSON.stringify(OWNER)}, corrupt);
        await window.dailyHubFixture.auth(${JSON.stringify(OWNER)}, 3);
    })()`);
    state = await record('offline-corrupt-entry-rejected'); assert.equal(state.monthCount, '0'); assert.equal(state.fetchedAt, '');
    await network(false);
    await waitForSmoke(browser.client, 'window.dailyHubFixture.state().owner === "browser-snapshot-A" && window.dailyHubFixture.state().monthCount === "3" && !!window.dailyHubFixture.state().fetchedAt', controller.signal);
    await browser.client.evaluate(`window.dailyHubFixture.auth(${JSON.stringify(EMPTY_OWNER)}, 0)`);
    state = await record('fresh-online-empty');
    const emptyTimestamp = state.fetchedAt;
    evidence.beforeEmptyRestart = { startup: state.startupConfig, next: state.nextStartConfig };
    assert.deepEqual(state.nextStartConfig, { owner: EMPTY_OWNER, count: 0 });
    assert.equal(state.monthCount, '0'); assert.ok(emptyTimestamp);
    assert.equal(state.reads.filter(read => read.weekly && read.path.includes(EMPTY_OWNER)).length, 1);
    assert.equal(state.reads.filter(read => read.latest && read.path.includes(EMPTY_OWNER)).length, 1);
    await closeBrowser();
    await launch(true, false, { owner: EMPTY_OWNER, count: 0 });
    state = await record('empty-offline-full-process-restart');
    assert.equal(state.owner, EMPTY_OWNER); assert.equal(state.monthCount, '0'); assert.equal(state.fetchedAt, emptyTimestamp);
    assert.equal(state.reads.length, 0); assert.equal(state.limited, true); assert.match(state.status, /Sin conexión|Offline/);
    await screenshot('empty-offline-restart');
    await closeBrowser();
    await launch(true, true, { owner: EMPTY_OWNER, count: 0 });
    state = await record('injected-indexeddb-open-failure');
    assert.equal(state.monthCount, '0'); assert.equal(state.fetchedAt, ''); assert.equal(state.reads.length, 0); assert.equal(state.limited, true);
    evidence.assertionsPassed = true;
} catch (error) {
    evidence.status = 'failed'; evidence.error = error.stack || error.message;
    if (error.browserDiagnostics) evidence.browserDiagnostics = error.browserDiagnostics;
    if (browser?.client) {
        try { evidence.failurePage = await browser.client.evaluate('({ url: location.href, text: document.body.innerText })'); await screenshot('failure'); }
        catch (captureError) { evidence.captureError = captureError.message; }
    }
    process.exitCode = 1;
} finally {
    const cleanupErrors = [];
    const cleanup = async (step, action) => {
        try { await action(); }
        catch (error) { cleanupErrors.push({ step, message: error.message }); }
    };
    await cleanup('browser', async () => {
        await closeBrowser();
        // Harness negative control, after the actual owned browser is closed.
        if (process.env.DAILY_HUB_SMOKE_FORCE_CLEANUP_FAILURE === '1') throw new Error('Injected Daily Hub cleanup failure');
    });
    await cleanup('fixture-server', async () => {
        if (!fixture?.server.listening) return;
        fixture.server.closeAllConnections();
        await new Promise((resolve, reject) => fixture.server.close(error => error ? reject(error) : resolve()));
    });
    await cleanup('owned-profile', async () => {
        if (!profile) return;
        const resolved = path.resolve(profile);
        if (!resolved.startsWith(`${path.resolve(os.tmpdir())}${path.sep}`) || !path.basename(resolved).startsWith('gym-daily-hub-profile-')) throw new Error('Unsafe owned profile cleanup target');
        await fs.rm(resolved, { recursive: true, force: true, maxRetries: 4, retryDelay: 100 });
    });
    clearTimeout(deadline);
    if (controller.signal.aborted) evidence.deadlineError = controller.signal.reason.message;
    await cleanup('trace', () => fs.writeFile(path.join(OUTPUT, 'trace.json'), `${JSON.stringify(trace, null, 2)}\n`));
    evidence.cleanupErrors = cleanupErrors;
    evidence.status = evidence.assertionsPassed && !evidence.error && !evidence.deadlineError && !cleanupErrors.length ? 'passed' : 'failed';
    if (evidence.status !== 'passed') process.exitCode = 1;
    evidence.completedAt = new Date().toISOString();
    await fs.writeFile(path.join(OUTPUT, 'evidence.json'), `${JSON.stringify(evidence, null, 2)}\n`);
    console.log(`[daily-hub-snapshot] ${evidence.status}; artifacts ${OUTPUT}`);
}
