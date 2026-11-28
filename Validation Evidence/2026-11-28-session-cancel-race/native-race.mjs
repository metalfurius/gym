import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { execFileSync } from 'node:child_process';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { createServer } from 'node:http';
import { openSmokeBrowser, waitForSmoke, removeSmokeProfile } from '../../scripts/browser-smoke-driver.mjs';
import { connectOwnedChromium } from '../../scripts/browser-cdp-target.mjs';

const root = process.cwd(), base = 'c872d978bd1504869ee1802b82b242af5f4cb9d2';
const baseline = process.argv.includes('--baseline'), negative = process.argv.includes('--negative-cleanup');
const mode = baseline ? 'baseline' : negative ? 'negative' : 'candidate';
const output = path.resolve(process.env.CANCEL_RACE_EVIDENCE_DIR || 'Validation Evidence/2026-11-28-session-cancel-race', `native-${mode}`);
await fs.mkdir(output);
const signal = AbortSignal.timeout(90_000), trace = [], connections = [], servers = [], cleanupErrors = [];
const source = file => baseline ? Promise.resolve(execFileSync('git', ['show', `${base}:${file}`], { stdio: ['ignore', 'pipe', 'pipe'] })) : fs.readFile(file);
const hash = value => crypto.createHash('sha256').update(value).digest('hex');
const result = { status: 'running', runId: crypto.randomUUID(), base, baseline, negative,
    scope: 'Native tabs, actual session/outbox/cache modules, real IDB and WebLocks; synthetic per-tab SDK backend explicitly transferred, no live services', scenarios: [] };
let browser, profile;
const event = (stage, detail = {}) => trace.push({ method: 'SessionCancelRace.stage', params: { runId: result.runId, stage, ...detail } });

async function startFixture(type) {
    const remove = type === 'session.delete';
    const imports = Object.fromEntries(['app', 'auth', 'firestore'].map(name => [`https://www.gstatic.com/firebasejs/11.6.1/firebase-${name}.js`, `/tests/mocks/firebase-${name}.js`]));
    const html = `<!doctype html><title>Session attempt rejection race</title><script type="importmap">${JSON.stringify({ imports })}</script><script type="module">
import{OfflineManager}from'/js/utils/offline-manager.js';import{LocalFirstCache,localFirstCache}from'/js/utils/local-first-cache.js';
import{DurableOutbox}from'/js/utils/durable-outbox.js';import{beginAccountSession}from'/js/utils/account-scope.js';
import{writeSessionDocument}from'/js/utils/session-store.js';import{seedSyncProtocol}from'/tests/utils/sync-protocol-fixture.js';
import{__firestoreState}from'/tests/mocks/firebase-state.js';
beginAccountSession('A');seedSyncProtocol('A',{activated:true});window.serverState=__firestoreState;window.cache=localFirstCache;
window.write=invocation=>writeSessionDocument({},'A','same-session',${remove ? 'null' : "{userId:'A',label:'original'}"},{remove:${remove},invocation});
window.q=new OfflineManager({outbox:new DurableOutbox(new LocalFirstCache())});q.setActiveUser('A');q.registerOperationHandler(${JSON.stringify(type)},(_payload,invocation)=>write(invocation));
window.seed=()=>writeSessionDocument({},'A','same-session',{userId:'A',label:'original'});
await q.restorePersistedQueue();await cache.initialize();window.ready=true;</script>`;
    const server = createServer(async (request, response) => {
        try {
            const pathname = new URL(request.url, 'http://localhost').pathname;
            if (pathname === '/fixture') { response.writeHead(200, { 'Content-Type': 'text/html' }); response.end(html); return; }
            if (pathname === '/js/auth.js') { response.writeHead(200, { 'Content-Type': 'application/javascript' }); response.end("export const getCurrentUser=()=>({uid:'A'});"); return; }
            const file = path.resolve(root, `.${pathname}`); if (!file.startsWith(`${root}${path.sep}`)) throw new Error('Outside fixture');
            const body = await source(path.relative(root, file).replaceAll('\\', '/'));
            response.writeHead(200, { 'Content-Type': 'application/javascript' }); response.end(body);
        } catch { response.writeHead(404); response.end(); }
    });
    servers.push(server);
    await new Promise((resolve, reject) => { server.once('error', reject); server.listen(0, '127.0.0.1', resolve); });
    return `http://127.0.0.1:${server.address().port}/fixture`;
}
async function open(url) {
    const connection = await connectOwnedChromium(browser.owner, profile, url, item => trace.push(item), signal);
    connections.push(connection); await waitForSmoke(connection.client, 'window.ready===true', signal); return connection;
}
const snapshot = connection => connection.client.evaluate(`(async()=>{const s=await q.outbox.read();return {outcome:s.acknowledgements.get('same-queue')||null,
    pending:q.getPendingCount(),barriers:(await cache.invalidationRows()).filter(row=>row.value?.pending).length,
    nativeIdb:cache.needsIndexedDb(),locks:!!navigator.locks,entry:s.intents.get('same-queue')}})()`);
try {
    const files = ['js/modules/session-manager.js', 'js/modules/history-manager.js', 'js/utils/offline-manager.js', 'js/utils/local-first-cache.js',
        'js/utils/session-store.js', 'js/utils/owned-transaction.js', 'js/utils/durable-outbox.js', 'js/utils/outbox-journal-storage.js', 'js/utils/outbox-order.js',
        'tests/mocks/firebase-firestore.js', 'tests/utils/sync-protocol-fixture.js'];
    result.sourceHashesLf = Object.fromEntries(await Promise.all(files.map(async file => [file, hash((await source(file)).toString('utf8').replace(/\r\n?/g, '\n'))])));
    profile = await fs.mkdtemp(path.join(os.tmpdir(), 'gym-smoke-session-cancel-race-'));
    browser = await openSmokeBrowser('chromium', 'about:blank', profile, item => trace.push(item), signal); connections.push(browser); result.browser = browser.version;
    for (const type of ['quicklog.save', 'session.save', 'session.delete']) {
        const url = await startFixture(type), a = await open(url), b = await open(url);
        const proof = { type, origin: new URL(url).origin }; result.scenarios.push(proof);
        if (type === 'session.delete') await a.client.evaluate('seed()');
        await a.client.evaluate(`(async()=>{const m=await import('/tests/mocks/firebase-firestore.js');m.__setMockTransactionAuthorization(()=>{throw Object.assign(new Error('Denied A'),{code:'permission-denied'});});
            let release;window.gate=new Promise(resolve=>{release=resolve});window.releaseA=release;
            window.first=q.executeWithOfflineHandling(async invocation=>{try{return await write(invocation)}catch(error){window.rejectedAttemptReady=true;await gate;throw error}},'save',true,
            {type:${JSON.stringify(type)},payload:{userId:'A',sessionId:'same-session',originalDate:'2026-11-28T10:00:00.123Z'}},{id:'same-queue',timestamp:42}).then(()=>({ok:true}),error=>({code:error.code,queueId:error.queueId}));return true})()`);
        await waitForSmoke(a.client, 'window.rejectedAttemptReady===true', signal);
        proof.afterRejectedAttempt = await snapshot(a); assert.equal(proof.afterRejectedAttempt.barriers, 0);
        const before = await a.client.evaluate('[...serverState.documents]');
        await b.client.evaluate(`serverState.documents.clear();for(const[key,value]of${JSON.stringify(before)})serverState.documents.set(key,value);`);
        proof.applied = await b.client.evaluate(`(async()=>{const m=await import('/tests/mocks/firebase-firestore.js');m.__setMockTransactionAfterCommit(()=>{throw Object.assign(new Error('B applied but acknowledgement lost'),{code:'unavailable'})});
            await q.restorePersistedQueue();await q.processPendingOperations();return{revision:serverState.documents.get('users/A/app_data/session_revision').revision,
            receipt:serverState.documents.get('users/A/session_mutations/same-session/receipts/${type === 'session.delete' ? 'delete' : 'create'}'),server:[...serverState.documents]}})()`);
        assert.equal(proof.applied.revision, type === 'session.delete' ? 2 : 1); assert.equal(proof.applied.receipt.changed, true);
        proof.rejected = await a.client.evaluate('(async()=>{releaseA();return await first})()');
        const cold = await open(url); proof.cold = await snapshot(cold);
        // Record the entire counterexample before a positive assertion fails.
        event('cold-observed', { type, outcome: proof.cold.outcome, pending: proof.cold.pending, barriers: proof.cold.barriers });
        assert.equal(proof.rejected.code, 'sync/queued'); assert.equal(proof.rejected.queueId, 'same-queue');
        assert.equal(proof.cold.outcome, null); assert.equal(proof.cold.pending, 1); assert.equal(proof.cold.barriers, 8);
        assert.equal(proof.cold.nativeIdb, true); assert.equal(proof.cold.locks, true);
        assert.deepEqual(proof.cold.entry.descriptor, proof.afterRejectedAttempt.entry.descriptor); assert.equal(proof.cold.entry.timestamp, proof.afterRejectedAttempt.entry.timestamp);
        await cold.client.evaluate(`serverState.documents.clear();for(const[key,value]of${JSON.stringify(proof.applied.server)})serverState.documents.set(key,value);`);
        await cold.client.evaluate('q.processPendingOperations()'); proof.recovered = await snapshot(cold);
        assert.equal(proof.recovered.outcome, 'accepted'); assert.equal(proof.recovered.pending, 0); assert.equal(proof.recovered.barriers, 0);
        proof.finalRevision = await cold.client.evaluate("serverState.documents.get('users/A/app_data/session_revision').revision"); assert.equal(proof.finalRevision, proof.applied.revision);
        const attempts = await cold.client.evaluate("import('/tests/mocks/firebase-firestore.js').then(m=>m.__getMockTransactionAttempts())");
        await cold.client.evaluate('q.processPendingOperations()');
        assert.equal(await cold.client.evaluate("import('/tests/mocks/firebase-firestore.js').then(m=>m.__getMockTransactionAttempts())"), attempts);
        const finalCold = await open(url); proof.acceptedCold = await snapshot(finalCold); assert.equal(proof.acceptedCold.outcome, 'accepted'); assert.equal(proof.acceptedCold.pending, 0);
        proof.assertionsCompleted = true;
        for (const connection of [a, b, cold, finalCold]) { const closed = await browser.client.send('Target.closeTarget', { targetId: connection.targetId }); assert.equal(closed.success, true); }
    }
    result.assertionsCompleted = true;
} catch (error) { result.primaryError = error.stack || error.message; }
finally {
    const cleanup = async (stage, operation) => { try { await operation(); event(stage); } catch (error) { cleanupErrors.push({ stage, message: error.message }); } };
    await cleanup('cleanup-owner', async () => { if (browser) await browser.owner.close(); else if (profile) await removeSmokeProfile(profile); if (negative) throw new Error('Injected cleanup failure after actual owner close'); });
    for (const connection of connections) await cleanup('cleanup-connection', () => connection.client.close());
    for (const server of servers) await cleanup('cleanup-server', async () => { server.closeAllConnections(); await new Promise((resolve, reject) => server.close(error => error ? reject(error) : resolve())); });
    result.serversClosed = servers.every(server => !server.listening); result.cleanupErrors = cleanupErrors;
    if (signal.aborted) result.primaryError ||= signal.reason.message;
    result.status = result.primaryError || cleanupErrors.length ? 'failed' : 'passed';
    await fs.writeFile(path.join(output, 'trace.json'), `${JSON.stringify(trace, null, 2)}\n`);
    await fs.writeFile(path.join(output, 'result.json'), `${JSON.stringify(result, null, 2)}\n`);
}
console.log(JSON.stringify({ status: result.status, runId: result.runId, output, primaryError: result.primaryError, cleanupErrors }));
if (result.status !== 'passed') process.exitCode = 1;
