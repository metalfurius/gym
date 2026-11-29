#!/usr/bin/env node
// Real SDK/auth/Firestore and public export UI. Credentials stay in memory.
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import crypto from 'node:crypto';
import process from 'node:process';
import { createServer } from 'node:http';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { openSmokeBrowser, removeSmokeProfile, waitForSmoke } from './browser-smoke-driver.mjs';

const ROOT = fileURLToPath(new URL('..', import.meta.url));
const PROJECT = 'gymm-178fb';
const OWNERS = { primary: '6WE3vNHVpcSE6vPeku9xowLmrXm2', other: 'UJEfXd7U2YZOJckimFs5JkHaZiV2' };
const expectedHead = process.argv[2];
assert.match(expectedHead || '', /^[a-f0-9]{40}$/, 'Supply the frozen full source SHA');
const git = args => execFileSync('git', args, { cwd: ROOT, encoding: null, maxBuffer: 20_000_000 });
assert.equal(git(['rev-parse', 'HEAD']).toString().trim(), expectedHead);
assert.equal(git(['status', '--porcelain']).toString().trim(), '', 'Frozen clean checkout required');
let credentials = JSON.parse(process.env.GYM_BACKUP_QA_CREDENTIALS_JSON || 'null');
delete process.env.GYM_BACKUP_QA_CREDENTIALS_JSON;
for (const account of ['primary', 'other']) {
    assert.equal(typeof credentials?.[account]?.email, 'string', 'Designated credentials required');
    assert.equal(typeof credentials?.[account]?.password, 'string', 'Designated credentials required');
}
const output = await fs.mkdtemp(path.join(os.tmpdir(), 'gym-backup-live-'));
const downloads = path.join(output, 'downloads');
await fs.mkdir(downloads);
const release = JSON.parse(git(['show', 'HEAD:release.json']));
const files = new Map();
const digest = bytes => crypto.createHash('sha256').update(bytes).digest('hex');
for (const name of new Set([...Object.keys(release.assets), 'index.html', 'manifest.json', 'release.json', 'sw.js'])) {
    assert(!path.posix.isAbsolute(name) && !name.split('/').includes('..'));
    const bytes = git(['show', 'HEAD:' + name]);
    if (release.assets[name]) assert.equal(digest(bytes), release.assets[name]);
    files.set('/gym/' + name, bytes);
}
const mime = { '.html': 'text/html', '.js': 'application/javascript', '.json': 'application/json',
    '.css': 'text/css', '.png': 'image/png', '.ico': 'image/x-icon', '.svg': 'image/svg+xml' };
const server = createServer((request, response) => {
    const url = new URL(request.url, 'http://127.0.0.1');
    const name = url.pathname === '/gym/' ? '/gym/index.html' : url.pathname;
    const bytes = files.get(name);
    if (!['GET', 'HEAD'].includes(request.method) || !bytes) { response.writeHead(404).end(); return; }
    response.writeHead(200, { 'Content-Type': mime[path.extname(name)] || 'application/octet-stream',
        'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff' });
    response.end(request.method === 'HEAD' ? undefined : bytes);
});
await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
const record = { sourceSha: expectedHead, revision: release.revision, startedAt: new Date().toISOString(),
    backend: 'Actual Firebase SDK/auth and fixed-project Firestore REST; no SDK/HTTP mock or request rewriting',
    appTransport: 'Immutable Git blobs with every release asset hash checked; owned loopback origin',
    syntheticOwners: OWNERS, publicDownloads: [], exporterRequests: [], downloadEvents: [], cleanupErrors: [] };
let profile, browser, failure;
const controller = new AbortController();
const deadline = setTimeout(() => controller.abort(Error('Actual backup UI QA exceeded 120 seconds')), 120_000);
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));

// Separate raw-response oracle: no application codec/model imports.
function expectedValue(value) {
    if (!value || typeof value !== 'object') return value;
    if (Array.isArray(value)) return value.map(expectedValue);
    return Object.fromEntries(Object.entries(value).map(([key, child]) => [key,
        key === 'doubleValue' && typeof child === 'number' ? Object.is(child, -0) ? '-0' : String(child)
            : key === 'geoPointValue' ? Object.fromEntries(Object.entries(child).map(([axis, number]) =>
                [axis, typeof number === 'number' ? Object.is(number, -0) ? '-0' : String(number) : number]))
                : expectedValue(child)]));
}
function reconcile(file, raw, owner) {
    assert.equal(file.owner.uid, owner);
    assert.equal(file.appRevision, release.revision);
    assert.equal(file.complete, true);
    assert.equal(file.consistency.atomicSnapshot, false);
    assert.equal(file.consistency.passes, 2);
    for (const name of ['sesiones_entrenamiento', 'routines', 'user_preferences']) {
        const expected = raw[name].map(doc => ({ id: doc.name.split('/').at(-1),
            fields: expectedValue(doc.fields || {}), createTime: doc.createTime, updateTime: doc.updateTime }))
            .sort((a, b) => a.id < b.id ? -1 : a.id > b.id ? 1 : 0);
        assert.deepEqual(file.collections[name].records, expected);
        assert.equal(file.collections[name].count, expected.length);
        assert.equal(file.collections[name].reachedEnd, true);
    }
}
try {
    profile = await fs.mkdtemp(path.join(os.tmpdir(), 'gym-smoke-backup-live-'));
    browser = await openSmokeBrowser('chromium', 'http://127.0.0.1:' + server.address().port + '/gym/', profile, event => {
        if (['Browser.downloadWillBegin', 'Browser.downloadProgress'].includes(event.method)) {
            const p = event.params;
            record.downloadEvents.push({ method: event.method, guid: p.guid, state: p.state,
                suggestedFilename: p.suggestedFilename, receivedBytes: p.receivedBytes, totalBytes: p.totalBytes });
        }
        if (event.method === 'Network.requestWillBeSent') {
            try {
                const url = new URL(event.params.request.url);
                if (url.origin === 'https://firestore.googleapis.com'
                    && /^\/v1\/projects\/gymm-178fb\/databases\/\(default\)\/documents\/users\/[^/]+\/(?:sesiones_entrenamiento|routines|app_data\/user_preferences)$/.test(url.pathname)) {
                    record.exporterRequests.push({ at: new Date().toISOString(), method: event.params.request.method,
                        path: url.pathname, pageTokenPresent: url.searchParams.has('pageToken') });
                }
            } catch { /* Ignore non-HTTP browser metadata; never retain request bodies/headers. */ }
        }
    }, controller.signal);
    record.browser = browser.version;
    const client = browser.client;
    const wait = expression => waitForSmoke(client, expression, controller.signal);
    const key = async (name, modifiers = 0) => {
        const windowsVirtualKeyCode = name === 'Enter' ? 13 : name === 'Escape' ? 27 : 9;
        await client.send('Input.dispatchKeyEvent', { type: 'keyDown', key: name, code: name, modifiers,
            windowsVirtualKeyCode, ...(name === 'Enter' ? { text: '\r', unmodifiedText: '\r' } : {}) });
        await client.send('Input.dispatchKeyEvent', { type: 'keyUp', key: name, code: name, modifiers, windowsVirtualKeyCode });
    };
    const publicEnter = async selector => {
        await wait('(()=>{const e=document.querySelector(' + JSON.stringify(selector) + ');return !!e&&!e.disabled&&e.getClientRects().length>0})()');
        await client.evaluate('document.querySelector(' + JSON.stringify(selector) + ').focus()');
        await key('Enter');
    };
    const login = async account => {
        const pair = credentials[account];
        await wait('!!document.getElementById("auth-email")&&!document.getElementById("auth-view").classList.contains("hidden")');
        // Secret values exist only in this process and its owned browser's UI.
        await client.evaluate('(()=>{document.getElementById("auth-email").value=' + JSON.stringify(pair.email)
            + ';document.getElementById("auth-password").value=' + JSON.stringify(pair.password) + ';})()');
        await publicEnter('#login-email-btn');
        await wait('(async()=>{const {getCurrentUser}=await import("./js/utils/auth-state.js");return getCurrentUser()?.uid==='
            + JSON.stringify(OWNERS[account]) + '&&!document.getElementById("dashboard-view").classList.contains("hidden")})()');
        await wait('(async()=>{const {offlineManager:m}=await import("./js/utils/offline-manager.js");return m.queueViewVerified&&!m.isProcessing&&m.pendingOperations.length===0})()');
    };
    const readRaw = () => client.evaluate('(async()=>{const {getCurrentUser}=await import("./js/utils/auth-state.js");'
        + 'const user=getCurrentUser();if(!' + JSON.stringify(Object.values(OWNERS)) + '.includes(user?.uid))throw Error("Unexpected QA owner");'
        + 'const token=await user.getIdToken();const base="https://firestore.googleapis.com/v1/projects/' + PROJECT
        + '/databases/(default)/documents/users/"+encodeURIComponent(user.uid)+"/";const result={};'
        + 'for(const name of ["sesiones_entrenamiento","routines","app_data/user_preferences"]){const docs=[];let cursor="";'
        + 'do{const u=new URL(base+name);if(name!=="app_data/user_preferences"){u.searchParams.set("pageSize","100");u.searchParams.set("orderBy","__name__");if(cursor)u.searchParams.set("pageToken",cursor)}'
        + 'const response=await fetch(u,{headers:{Authorization:"Bearer "+token},cache:"no-store"});'
        + 'if(response.status===404&&name==="app_data/user_preferences")break;if(!response.ok)throw Error("Raw read HTTP "+response.status);'
        + 'const data=await response.json();if(name==="app_data/user_preferences")docs.push(data);else docs.push(...(data.documents||[]));cursor=data.nextPageToken||"";'
        + '}while(cursor);result[name==="app_data/user_preferences"?"user_preferences":name]=docs;}return result})()');
    const openSettings = async language => {
        await client.evaluate('(()=>{const e=document.getElementById("language-select");e.value=' + JSON.stringify(language)
            + ';e.dispatchEvent(new Event("change",{bubbles:true}))})()');
        await publicEnter('#settings-btn');
        await wait('document.getElementById("settings-modal").style.display==="block"&&!document.getElementById("backup-export-section").hidden');
    };
    const prepare = async () => {
        await client.evaluate('document.getElementById("backup-source").focus()');
        await key('Tab');
        assert.equal(await client.evaluate('document.activeElement.id'), 'backup-prepare');
        await key('Enter');
    };
    const capture = async label => {
        for (const [selector, suffix] of [['#backup-export-section', ''], ['#backup-summary', '-summary']]) {
            await client.evaluate('document.querySelector(' + JSON.stringify(selector) + ').scrollIntoView({block:"center"})');
            const geometry = await client.evaluate('(()=>{const e=document.querySelector(' + JSON.stringify(selector)
                + '),r=e.getBoundingClientRect(),m=document.querySelector(".settings-modal-content").getBoundingClientRect();'
                + 'const left=Math.max(r.left,m.left,0),top=Math.max(r.top,m.top,0),right=Math.min(r.right,m.right,innerWidth),bottom=Math.min(r.bottom,m.bottom,innerHeight);'
                + 'return {clip:{x:left+scrollX,y:top+scrollY,width:right-left,height:bottom-top,scale:1},'
                + 'allSummaryRowsVisible:[...document.querySelectorAll("#backup-summary li")].every(row=>{const b=row.getBoundingClientRect();return b.top>=Math.max(m.top,0)&&b.bottom<=Math.min(m.bottom,innerHeight)})}})()');
            assert(geometry.clip.width > 0 && geometry.clip.height > 0, 'Capture must intersect the visible modal');
            if (suffix) assert.equal(geometry.allSummaryRowsVisible, true, 'Every collection count and as-of row must be visible');
            const png = await client.send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: true, clip: geometry.clip });
            await fs.writeFile(path.join(output, label + suffix + '.png'), Buffer.from(png.data, 'base64'));
            (record.screenshots ??= []).push({ label: label + suffix, selector, ...geometry });
        }
    };
    const download = async label => {
        const start = record.downloadEvents.length;
        assert.equal(await client.evaluate('document.activeElement.id'), 'backup-status');
        await key('Tab', 8);
        assert.equal(await client.evaluate('document.activeElement.id'), 'backup-download');
        await key('Enter');
        let begin;
        const end = Date.now() + 10_000;
        while (Date.now() < end) {
            controller.signal.throwIfAborted();
            begin = record.downloadEvents.slice(start).find(e => e.method === 'Browser.downloadWillBegin');
            if (begin && record.downloadEvents.some(e => e.guid === begin.guid && e.state === 'completed')) break;
            await sleep(25);
        }
        assert(begin && record.downloadEvents.some(e => e.guid === begin.guid && e.state === 'completed'), 'Actual browser download required');
        assert.match(begin.guid, /^[a-f0-9-]+$/i);
        const bytes = await fs.readFile(path.join(downloads, begin.guid));
        const file = JSON.parse(bytes);
        await fs.writeFile(path.join(output, label + '.json'), bytes);
        record.publicDownloads.push({ label, sha256: digest(bytes), owner: file.owner.uid, source: file.source, complete: file.complete,
            counts: Object.fromEntries(Object.entries(file.collections).map(([name, value]) => [name, value.count])) });
        return file;
    };
    await client.send('Network.enable');
    await client.send('Browser.setDownloadBehavior', { behavior: 'allowAndName', downloadPath: downloads, eventsEnabled: true });
    const ownedWindow = await client.send('Browser.getWindowForTarget', { targetId: browser.targetId });
    await client.send('Browser.setWindowBounds', { windowId: ownedWindow.windowId, bounds: { width: 1280, height: 1000 } });
    record.ownedWindowBounds = await client.send('Browser.getWindowBounds', { windowId: ownedWindow.windowId });
    await client.send('Page.bringToFront');
    await login('primary');
    record.shell = await client.evaluate('({revision:document.querySelector("meta[name=gym-release-revision]")?.content,'
        + 'footer:document.getElementById("app-version-info")?.textContent,'
        + 'updateNotification:document.getElementById("update-notification")?.textContent||null})');
    assert.equal(record.shell.revision, release.revision);
    assert.equal(record.shell.footer, release.revision);
    record.primaryBefore = await readRaw();
    await openSettings('es');
    await prepare(); await wait('!document.getElementById("backup-download").hidden');
    const es = await download('cloud-es'); reconcile(es, record.primaryBefore, OWNERS.primary); await capture('cloud-es');
    await client.evaluate('(()=>{const e=document.getElementById("language-select");e.value="en";e.dispatchEvent(new Event("change",{bubbles:true}))})()');
    await prepare(); await wait('!document.getElementById("backup-download").hidden');
    const en = await download('cloud-en'); reconcile(en, record.primaryBefore, OWNERS.primary); await capture('cloud-en');
    const requestsBeforeOffline = record.exporterRequests.length;
    await client.send('Network.emulateNetworkConditions', { offline: true, latency: 0, downloadThroughput: -1, uploadThroughput: -1 });
    await wait('document.getElementById("backup-source").value==="local-only"');
    assert.equal(await client.evaluate('document.querySelector("#backup-source option[value=cloud]").disabled'), true);
    await prepare(); await wait('!document.getElementById("backup-download").hidden');
    const local = await download('local-only-en');
    assert.equal(local.complete, false); assert.equal(local.source, 'local-only'); assert.equal(local.owner.uid, OWNERS.primary);
    for (const name of ['sesiones_entrenamiento', 'routines', 'user_preferences']) {
        assert.deepEqual(local.collections[name].records, en.collections[name].records);
        assert.equal(local.collections[name].dataAsOf, en.exportedAt);
    }
    assert.equal(record.exporterRequests.length, requestsBeforeOffline);
    await capture('local-only-en');
    await client.send('Network.emulateNetworkConditions', { offline: false, latency: 800, downloadThroughput: -1, uploadThroughput: -1 });
    await client.evaluate('(()=>{const e=document.getElementById("backup-source");e.value="cloud";e.dispatchEvent(new Event("change"))})()');
    await prepare(); await wait('document.getElementById("backup-export-section").getAttribute("aria-busy")==="true"');
    await key('Escape');
    assert.equal(await client.evaluate('document.getElementById("backup-export-section").getAttribute("aria-busy")'), 'false');
    assert.equal(await client.evaluate('document.activeElement.id'), 'backup-prepare');
    assert.equal(await client.evaluate('document.getElementById("backup-download").hidden'), true);
    record.cancellation = { publicEscape: true, realRequestLatencyMs: 800, returnedFocus: 'backup-prepare', preparedResultCleared: true };
    await client.send('Network.emulateNetworkConditions', { offline: false, latency: 0, downloadThroughput: -1, uploadThroughput: -1 });
    record.primaryAfter = await readRaw(); assert.deepEqual(record.primaryAfter, record.primaryBefore);
    await client.evaluate('document.querySelector(".settings-modal-close").click()');
    await publicEnter('#logout-btn');
    await wait('(async()=>{const {getCurrentUser}=await import("./js/utils/auth-state.js");return !getCurrentUser()})()');
    assert.equal(await client.evaluate('document.getElementById("backup-download").hidden'), true);
    assert.equal(await client.evaluate('document.getElementById("backup-summary").hidden'), true);
    await login('other'); record.otherBefore = await readRaw(); await openSettings('en');
    await prepare(); await wait('!document.getElementById("backup-download").hidden');
    const other = await download('other-cloud-en'); reconcile(other, record.otherBefore, OWNERS.other);
    await capture('other-cloud-en'); record.otherAfter = await readRaw(); assert.deepEqual(record.otherAfter, record.otherBefore);
    record.keyboard = { prepare: 'Tab+Enter', download: 'Shift+Tab+Enter', cancellation: 'Escape', focusAssertions: true };
    record.scope = { bothActualOwners: true, authChangeClearedPreparedFile: true, primaryDomainUnchanged: true,
        otherDomainUnchanged: true, noDirectBackendWrite: true, noMock: true, noPhysicalIosClaim: true };
} catch (error) {
    failure = error; record.error = { name: error.name, message: error.message };
} finally {
    credentials = null;
    try { if (browser) await browser.owner.close(); else if (profile) await removeSmokeProfile(profile); }
    catch (error) { record.cleanupErrors.push(error.message); failure ||= error; }
    server.closeAllConnections(); await new Promise(resolve => server.close(resolve)); clearTimeout(deadline);
    if (controller.signal.aborted) failure ||= controller.signal.reason;
    record.status = failure ? 'failed' : 'passed'; record.completedAt = new Date().toISOString();
    await fs.writeFile(path.join(output, 'result.json'), JSON.stringify(record, null, 2) + '\n');
    console.log(JSON.stringify({ status: record.status, output, cleanupErrors: record.cleanupErrors,
        sourceSha: expectedHead, publicDownloads: record.publicDownloads.length }));
}
if (failure) process.exitCode = 1;
