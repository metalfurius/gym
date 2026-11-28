import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { createServer } from 'node:http';
import { execFileSync } from 'node:child_process';
import { openSmokeBrowser, waitForSmoke, removeSmokeProfile } from '../../scripts/browser-smoke-driver.mjs';
import { connectOwnedChromium } from '../../scripts/browser-cdp-target.mjs';

const root = process.cwd(), base = 'cc389d42320ecf6bf11949203505cca06ceb08b0';
const baseline = process.argv.includes('--baseline'), negative = process.argv.includes('--negative-cleanup');
const mode = process.argv.includes('--read-denied') ? 'read-denied' : process.argv.includes('--unknown') ? 'unknown' : process.argv.includes('--split') ? 'split' : 'rejected';
assert.ok(!baseline || mode === 'rejected');
const evidence = path.resolve(process.env.REJECTION_EVIDENCE_DIR || 'Validation Evidence/2026-11-28-rejected-session-barriers');
const output = path.join(evidence, `${baseline ? 'baseline' : negative ? 'negative' : 'native'}-${mode}`);
await fs.mkdir(output);
const signal = AbortSignal.timeout(100_000), trace = [], connections = [], cleanupErrors = [];
const source = file => baseline ? Promise.resolve(execFileSync('git', ['show', `${base}:${file}`], { stdio: ['ignore', 'pipe', 'pipe'] })) : fs.readFile(file);
const hash = value => crypto.createHash('sha256').update(value).digest('hex');
const result = { status: 'running', runId: crypto.randomUUID(), base, mode, baseline, negative,
    scope: 'Actual app, native Chromium storage, synthetic transaction-capable SDK; no live backend',
    runnerSha256Lf: hash((await fs.readFile(process.argv[1], 'utf8')).replace(/\r\n?/g, '\n')) };
let browser, page, server, profile;
const evaluate = code => page.client.evaluate(code);
const snapshot = () => evaluate(`(async()=>{const state=await q.outbox.read();const{__firestoreState:s}=await import('/tests/mocks/firebase-state.js');
    const{__getMockTransactionAttempts}=await import('/tests/mocks/firebase-firestore.js');return{
    revision:s.documents.get('users/rejected-native-owner/app_data/session_revision').revision,
    documents:[...s.documents.keys()].filter(key=>key.includes('/sesiones_entrenamiento/')),
    pending:(await c.invalidationRows()).filter(row=>row.value?.pending),cache:await c.getEntry('daily-hub:rejected-native-owner:weekly'),
    entries:state.entries,acks:[...state.acknowledgements],intents:[...state.intents.values()],count:document.getElementById('daily-hub-month-count').textContent,
    pendingCount:q.getPendingCount(),online:navigator.onLine,idb:c.needsIndexedDb(),sdkAttempts:__getMockTransactionAttempts()};})()`);
try {
    const sources = ['js/app.js', 'js/modules/session-manager.js', 'js/modules/history-manager.js', 'js/utils/local-first-cache.js',
        'js/utils/owned-transaction.js', 'js/utils/session-store.js', 'js/utils/offline-manager.js', 'js/utils/durable-outbox.js',
        'js/utils/outbox-order.js', 'js/utils/outbox-journal-storage.js', 'tests/mocks/firebase-firestore.js',
        'tests/browser/outbox-app-bootstrap.js', 'tests/browser/outbox-app-environment.js'];
    result.sourceHashesLf = Object.fromEntries(await Promise.all(sources.map(async file => [file, hash((await source(file)).toString('utf8').replace(/\r\n?/g, '\n'))])));
    const imports = Object.fromEntries(['app', 'auth', 'firestore'].map(name => [`https://www.gstatic.com/firebasejs/11.6.1/firebase-${name}.js`, `/tests/mocks/firebase-${name}.js`]));
    const html = (await source('index.html')).toString('utf8')
        .replace('<head>', `<head><script type="importmap">${JSON.stringify({ imports })}</script><script>localStorage.setItem('__outbox_browser_fixture_owner__','rejected-native-owner');Object.defineProperty(navigator,'serviceWorker',{configurable:true,value:undefined});</script>`)
        .replace(/\s*<link\b[^>]*https:\/\/fonts\.[^>]*>/g, '').replace(/<script src="https:\/\/cdn\.jsdelivr\.net\/[^"]+"><\/script>/, '')
        .replace('src="js/app.js"', 'src="/bootstrap"');
    const bootstrap = `import '/tests/browser/outbox-app-environment.js';import{setCalendarClock}from'/js/utils/calendar-clock.js';setCalendarClock(()=>new Date('2026-11-28T12:00:00Z'));await import('/tests/browser/outbox-app-bootstrap.js');`;
    server = createServer(async (request, response) => {
        try {
            const pathname = new URL(request.url, 'http://localhost').pathname;
            if (['/blank', '/app', '/bootstrap'].includes(pathname)) {
                response.writeHead(200, { 'Content-Type': pathname === '/bootstrap' ? 'application/javascript' : 'text/html', 'Cache-Control': 'no-store' });
                response.end(pathname === '/blank' ? '<!doctype html><title>Owned fixture</title>' : pathname === '/app' ? html : bootstrap); return;
            }
            const file = path.resolve(root, `.${pathname}`); if (!file.startsWith(`${root}${path.sep}`)) throw new Error('Outside fixture');
            const body = await source(path.relative(root, file).replaceAll('\\', '/'));
            response.writeHead(200, { 'Content-Type': pathname.endsWith('.css') ? 'text/css' : 'application/javascript', 'Cache-Control': 'no-store' }); response.end(body);
        } catch { response.writeHead(404); response.end(); }
    });
    await new Promise((resolve, reject) => { server.once('error', reject); server.listen(0, '127.0.0.1', resolve); });
    const origin = `http://127.0.0.1:${server.address().port}`; result.origin = origin;
    profile = await fs.mkdtemp(path.join(os.tmpdir(), 'gym-smoke-rejected-barriers-'));
    browser = await openSmokeBrowser('chromium', `${origin}/blank`, profile, item => trace.push(item), signal); connections.push(browser); result.browser = browser.version;
    const openApp = async cold => {
        page = await connectOwnedChromium(browser.owner, profile, `${origin}/app${cold ? '?coldCapture' : ''}`, item => trace.push(item), signal); connections.push(page);
        await waitForSmoke(page.client, '!!window.appOutboxFixture', signal);
        await evaluate(`(async()=>{window.q=(await import('/js/utils/offline-manager.js')).offlineManager;window.c=(await import('/js/utils/local-first-cache.js')).localFirstCache;await appOutboxFixture.settleOwner();})()`);
    };
    await openApp(false);
    await evaluate(`(async()=>{await appOutboxFixture.configure('rejected-native-owner');const{writeSessionDocument}=await import('/js/utils/session-store.js');const{db}=await import('/js/firebase-config.js');const{MockTimestamp}=await import('/tests/mocks/firebase-state.js');
        await writeSessionDocument(db,'rejected-native-owner','retained',{userId:'rejected-native-owner',nombreEntrenamiento:'Retained',ejercicios:[],fecha:MockTimestamp.fromDate(new Date('2026-11-28T10:00:00Z'))});await appOutboxFixture.settleOwner();})()`);
    result.before = await snapshot(); assert.equal(result.before.revision, 1); assert.equal(result.before.cache.value.sessions.length, 1);
    await evaluate(`(async()=>{const m=await import('/tests/mocks/firebase-firestore.js');
        ${mode === 'split' ? "m.__setMockTransactionBeforeCommit(()=>{throw Object.assign(new Error('Unknown transport'),{code:'unavailable'});});" : ['unknown', 'read-denied'].includes(mode)
            ? "m.__setMockTransactionAfterCommit(({attempt})=>attempt===1?'retry':undefined);m.__setMockTransactionAuthorization(({attempt})=>{if(attempt===2)throw Object.assign(new Error('Missing or insufficient permissions'),{code:'permission-denied'});});"
            : "m.__setMockTransactionAuthorization(({writes})=>{if(writes.some(w=>w.reference.path.includes('/sesiones_entrenamiento/')))throw Object.assign(new Error('Missing or insufficient permissions'),{code:'permission-denied'});});"}})()`);
    result.save = await evaluate('appOutboxFixture.save()'); result.afterSave = await snapshot();
    if (mode === 'read-denied') {
        result.recoveryCount = await evaluate(`(async()=>{const m=await import('/tests/mocks/firebase-firestore.js');m.__resetMockFirestoreBehavior();
            const{recoverSessionInvalidations}=await import('/js/utils/session-store.js');const{db}=await import('/js/firebase-config.js');
            const recovered=await recoverSessionInvalidations(db,'rejected-native-owner');
            m.__setMockTransactionReadHandler(()=>{throw Object.assign(new Error('Read denied after receipt recovery'),{code:'permission-denied',name:'FirebaseError'});});return recovered;})()`);
        assert.equal(result.recoveryCount, 4); await evaluate('appOutboxFixture.replay()'); result.afterReadDenial = await snapshot();
        assert.equal(result.afterReadDenial.pendingCount, 1); assert.equal(result.afterReadDenial.pending.length, 0); assert.equal(result.afterReadDenial.revision, 2);
        assert.equal(result.afterReadDenial.acks.some(([id, outcome]) => outcome === 'cancelled' && result.afterSave.entries.some(entry => entry.id === id && entry.descriptor.type === 'quicklog.save')), false);
    }
    if (mode === 'split') {
        await evaluate(`(async()=>{const m=await import('/tests/mocks/firebase-firestore.js');m.__resetMockFirestoreBehavior();m.__setMockTransactionAuthorization(()=>{throw Object.assign(new Error('Missing or insufficient permissions'),{code:'permission-denied'});});})()`);
        result.secondSave = await evaluate('appOutboxFixture.save()'); result.afterSecond = await snapshot();
        assert.equal(result.save.queued, true); assert.equal(result.secondSave.ok, false);
        assert.equal(result.afterSecond.pending.length, 8); assert.equal(result.afterSecond.pendingCount, 1);
        assert.deepEqual([...new Set(result.afterSecond.pending.map(row => row.value.mutation.sessionId))], [result.afterSave.entries.find(entry => entry.descriptor.type === 'quicklog.save').descriptor.payload.sessionId]);
    }
    await evaluate(`(async()=>{(await import('/tests/mocks/firebase-firestore.js')).__resetMockFirestoreBehavior();${mode === 'rejected' ? 'await appOutboxFixture.settleOwner();' : ''}appOutboxFixture.persistFixtureBackend();})()`);
    result.online = await snapshot();
    const closed = await browser.client.send('Target.closeTarget', { targetId: page.targetId }); assert.equal(closed.success, true);
    await openApp(true); await page.client.send('Network.emulateNetworkConditions', { offline: true, latency: 0, downloadThroughput: -1, uploadThroughput: -1 });
    result.cold = await snapshot();
    if (mode === 'rejected') {
        assert.equal(result.save.ok, false); assert.equal(result.afterSave.revision, 1); assert.equal(result.afterSave.documents.length, 1);
        assert.equal(result.afterSave.pending.length, 0); assert.equal(result.online.count, '1');
        assert.equal(result.cold.pendingCount, 0); assert.equal(result.cold.count, '1'); assert.equal(result.cold.cache.value.sessions.length, 1);
        const intent = result.afterSave.intents.find(entry => entry.descriptor.type === 'quicklog.save');
        assert.equal(new Map(result.afterSave.acks).get(intent.id), 'cancelled');
    } else {
        assert.equal(result.save.queued, true); assert.equal(result.afterSave.pending.length, 8);
        assert.equal(result.cold.pending.length, mode === 'read-denied' ? 0 : 8); assert.equal(result.cold.pendingCount, 1);
        if (mode === 'read-denied' && result.cold.cache) assert.equal(result.cold.cache.value.sessions.length, 2);
        else assert.equal(result.cold.cache, null);
        const original = result.afterSave.entries.find(entry => entry.descriptor.type === 'quicklog.save');
        const restored = result.cold.entries.find(entry => entry.id === original.id);
        assert.deepEqual(restored.descriptor, original.descriptor); assert.equal(restored.timestamp, original.timestamp);
        await page.client.send('Network.emulateNetworkConditions', { offline: false, latency: 0, downloadThroughput: -1, uploadThroughput: -1 });
        await evaluate('delete navigator.onLine;appOutboxFixture.replay()'); result.recovered = await snapshot();
        assert.equal(result.recovered.pending.length, 0); assert.equal(result.recovered.pendingCount, 0); assert.equal(result.recovered.revision, 2);
        assert.equal(new Map(result.recovered.acks).get(original.id), 'accepted');
        await evaluate('appOutboxFixture.replay()'); result.duplicate = await snapshot();
        assert.equal(result.duplicate.sdkAttempts, result.recovered.sdkAttempts); assert.equal(result.duplicate.revision, 2);
    }
    const screenshot = await page.client.send('Page.captureScreenshot', { format: 'png' }); await fs.writeFile(path.join(output, 'final.png'), Buffer.from(screenshot.data, 'base64'));
    result.assertionsCompleted = true;
} catch (error) { result.error = error.stack || error.message; }
finally {
    const cleanup = async (step, action) => { try { await action(); } catch (error) { cleanupErrors.push({ step, message: error.message }); } };
    await cleanup('owner', async () => { if (browser) await browser.owner.close(); else if (profile) await removeSmokeProfile(profile); if (negative) throw new Error('Injected owner cleanup failure after actual close'); });
    for (const connection of connections) await cleanup('connection', () => connection.client.close());
    await cleanup('server', async () => { if (server?.listening) { server.closeAllConnections(); await new Promise((resolve, reject) => server.close(error => error ? reject(error) : resolve())); } });
    result.cleanupErrors = cleanupErrors; if (signal.aborted) result.error ||= signal.reason.message;
    await fs.writeFile(path.join(output, 'trace.json'), `${JSON.stringify(trace, null, 2)}\n`);
    result.status = result.error || cleanupErrors.length ? 'failed' : 'passed';
    await fs.writeFile(path.join(output, 'result.json'), `${JSON.stringify(result, null, 2)}\n`);
}
console.log(JSON.stringify({ status: result.status, runId: result.runId, output, error: result.error, cleanupErrors }));
if (result.status !== 'passed') process.exitCode = 1;
