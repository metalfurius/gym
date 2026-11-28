import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { execFileSync } from 'node:child_process';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { createServer } from 'node:http';
import { openSmokeBrowser, waitForSmoke, removeSmokeProfile } from '../../scripts/browser-smoke-driver.mjs';
import { connectOwnedChromium } from '../../scripts/browser-cdp-target.mjs';

const root = process.cwd(), base = '8ef3dcd060fcbfb123c6d8409a729277f6820c4b';
const baseline = process.argv.includes('--baseline'), negative = process.argv.includes('--negative-cleanup');
const dir = 'Validation Evidence/2026-11-28-weekly-cancel-race';
const output = path.resolve(process.env.WEEKLY_RACE_EVIDENCE_DIR || dir, baseline ? 'native-baseline' : negative ? 'native-negative' : 'native-candidate');
await fs.mkdir(output);
const signal = AbortSignal.timeout(90_000), trace = [], connections = [], cleanupErrors = [];
const source = file => baseline ? Promise.resolve(execFileSync('git', ['show', `${base}:${file}`], { stdio: ['ignore', 'pipe', 'pipe'] })) : fs.readFile(file);
const hash = data => crypto.createHash('sha256').update(data).digest('hex');
const result = { status: 'running', runId: crypto.randomUUID(), base, baseline, negative,
    scope: 'Actual Settings UI and transactional weekly utility; native multi-tab IDB journal; synthetic SDK/auth only, no live backend' };
let browser, profile, server;
const uid = 'weekly-native-owner', week = '2026-11-23', pref = `users/${uid}/app_data/user_preferences`;
const event = stage => trace.push({ method: 'WeeklyRace.stage', params: { runId: result.runId, stage } });
async function open(url, cold = false) {
    const page = await connectOwnedChromium(browser.owner, profile, `${url}/app${cold ? '?coldCapture=1' : ''}`, item => trace.push(item), signal);
    connections.push(page); await waitForSmoke(page.client, '!!window.appOutboxFixture', signal); return page;
}
const snapshot = page => page.client.evaluate(`(async()=>{const q=(await import('/js/utils/offline-manager.js')).offlineManager;const s=await q.outbox.read();return{entries:s.entries,intents:[...s.intents],acks:[...s.acknowledgements],pending:q.getPendingCount(),
    target:document.getElementById('weekly-target-days-select').value,conflictVisible:!document.getElementById('weekly-target-conflict-status').classList.contains('hidden'),
    nativeIdb:q.outbox.storage.cache.needsIndexedDb(),locks:!!navigator.locks}})()`);
try {
    const sources = ['js/app.js', 'js/utils/offline-manager.js', 'js/utils/weekly-preferences.js', 'js/utils/owned-transaction.js',
        'js/utils/durable-outbox.js', 'js/utils/outbox-order.js', 'js/utils/outbox-journal-storage.js', 'tests/mocks/firebase-firestore.js',
        'tests/browser/outbox-app-bootstrap.js', 'tests/browser/outbox-app-environment.js'];
    result.sourceHashesLf = Object.fromEntries(await Promise.all(sources.map(async file => [file, hash((await source(file)).toString('utf8').replace(/\r\n?/g, '\n'))])));
    const imports = Object.fromEntries(['app', 'auth', 'firestore'].map(name => [`https://www.gstatic.com/firebasejs/11.6.1/firebase-${name}.js`, `/tests/mocks/firebase-${name}.js`]));
    const html = (await source('index.html')).toString('utf8')
        .replace('<head>', `<head><script type="importmap">${JSON.stringify({ imports })}</script><script>localStorage.setItem('__outbox_browser_fixture_owner__',${JSON.stringify(uid)});Object.defineProperty(navigator,'serviceWorker',{configurable:true,value:undefined});</script>`)
        .replace(/\s*<link\b[^>]*https:\/\/fonts\.[^>]*>/g, '').replace(/<script src="https:\/\/cdn\.jsdelivr\.net\/[^"]+"><\/script>/, '')
        .replace('src="js/app.js"', 'src="/tests/browser/outbox-app-bootstrap.js"');
    server = createServer(async (request, response) => {
        try {
            const pathname = new URL(request.url, 'http://localhost').pathname;
            if (['/app', '/blank'].includes(pathname)) {
                response.writeHead(200, { 'Content-Type': 'text/html' });
                response.end(pathname === '/app' ? html : '<title>Owned weekly fixture</title>'); return;
            }
            const file = path.resolve(root, `.${pathname}`); if (!file.startsWith(`${root}${path.sep}`)) throw new Error('Outside fixture');
            const body = await source(path.relative(root, file).replaceAll('\\', '/'));
            response.writeHead(200, { 'Content-Type': pathname.endsWith('.css') ? 'text/css' : 'application/javascript' }); response.end(body);
        } catch { response.writeHead(404); response.end(); }
    });
    await new Promise((resolve, reject) => { server.once('error', reject); server.listen(0, '127.0.0.1', resolve); });
    const origin = `http://127.0.0.1:${server.address().port}`; result.origin = origin;
    profile = await fs.mkdtemp(path.join(os.tmpdir(), 'gym-smoke-weekly-cancel-race-'));
    browser = await openSmokeBrowser('chromium', `${origin}/blank`, profile, item => trace.push(item), signal); connections.push(browser); result.browser = browser.version;
    const a = await open(origin), b = await open(origin);
    await a.client.evaluate(`(async()=>{await appOutboxFixture.configure('${uid}');window.w=await import('/js/utils/weekly-preferences.js');window.q=(await import('/js/utils/offline-manager.js')).offlineManager;window.s=(await import('/tests/mocks/firebase-state.js')).__firestoreState;
        const current=()=>w.normalizeWeeklyState(s.documents.get('${pref}')||{});let stale;
        for(let i=0;i<6;i++){await w.persistWeeklyTargetOperation({},w.createWeeklyTargetOperation('${uid}','${week}',[4,2,6,4,6,3][i],current().weeklyTargetsByWeek['${week}'],'2026-11-23T10:0'+i+':00.000Z'));if(i===4)stale=w.createWeeklyTargetOperation('${uid}','${week}',5,current().weeklyTargetsByWeek['${week}'],'2026-11-23T10:04:30.000Z')}
        await appOutboxFixture.settleOwner();if(q.processingPromise)await q.processingPromise;
        q.queueOperation(null,'old conflict',{id:'old-conflict',descriptor:{type:'preferences.saveWeeklyTarget',payload:stale}});await q.persistQueue();await q.processPendingOperations();
        const m=await import('/tests/mocks/firebase-firestore.js');let denied=false,captured=false,release;window.gate=new Promise(resolve=>{release=resolve});window.releaseA=release;
        m.__setMockTransactionAuthorization(()=>{denied=true;throw Object.assign(new Error('Settings denied A'),{code:'permission-denied'})});m.__setMockDocumentResultHandler(async(snapshot,ref)=>{if(denied&&ref.path==='${pref}'&&!captured){captured=true;window.denialSnapshotReady=true;await gate}return snapshot});
        document.getElementById('weekly-target-days-select').value='5';document.getElementById('weekly-target-save-btn').click();return true})()`);
    await waitForSmoke(a.client, 'window.denialSnapshotReady===true', signal); result.before = await snapshot(a);
    result.replacement = result.before.entries.find(entry => entry.id !== 'old-conflict' && entry.descriptor.type === 'preferences.saveWeeklyTarget');
    assert.equal(result.replacement.descriptor.payload.baseRevision, 6); assert.deepEqual(result.replacement.descriptor.observedWeeklyConflictIds, ['old-conflict']);
    const backendSeed = await a.client.evaluate('appOutboxFixture.persistFixtureBackend();localStorage.getItem("__outbox_fixture_backend__")');
    result.applied = await b.client.evaluate(`(async()=>{const st=await import('/tests/mocks/firebase-state.js');st.__firestoreState.documents.clear();for(const[key,value]of JSON.parse(${JSON.stringify(backendSeed)},(_key,value)=>value?.__fixtureTimestamp?st.MockTimestamp.fromDate(new Date(value.__fixtureTimestamp)):value))st.__firestoreState.documents.set(key,value);
        const{OfflineManager}=await import('/js/utils/offline-manager.js');const w=await import('/js/utils/weekly-preferences.js');window.peer=new OfflineManager();peer.setActiveUser('${uid}');peer.registerOperationHandler('preferences.saveWeeklyTarget',p=>w.persistWeeklyTargetOperation({},p));
        const m=await import('/tests/mocks/firebase-firestore.js');m.__setMockTransactionAfterCommit(()=>{throw Object.assign(new Error('B committed response lost'),{code:'unavailable'})});await peer.restorePersistedQueue();await peer.processPendingOperations();appOutboxFixture.persistFixtureBackend();return{state:st.__firestoreState.documents.get('${pref}'),receipt:st.__firestoreState.documents.get('${pref}/weekly_operations/${result.replacement.descriptor.payload.operationId}'),pending:peer.getPendingCount()}})()`);
    assert.equal(result.applied.receipt.status, 'applied'); assert.equal(result.applied.receipt.revision, 7);
    // A and B SDK transports are independent synthetic instances. Carry the
    // verified backend snapshot into A before it resumes its stale read result.
    const applied = await b.client.evaluate('localStorage.getItem("__outbox_fixture_backend__")');
    await a.client.evaluate(`(async()=>{const st=await import('/tests/mocks/firebase-state.js');s.documents.clear();for(const[key,value]of JSON.parse(${JSON.stringify(applied)},(_key,value)=>value?.__fixtureTimestamp?st.MockTimestamp.fromDate(new Date(value.__fixtureTimestamp)):value))s.documents.set(key,value);releaseA()})()`);
    await waitForSmoke(a.client, '!document.getElementById("weekly-target-save-btn").disabled', signal); result.after = await snapshot(a);
    const cold = await open(origin, true); result.cold = await snapshot(cold);
    assert.equal(new Map(result.cold.acks).has(result.replacement.id), false); assert.equal(result.cold.pending, 2);
    assert.equal(result.cold.nativeIdb, true); assert.equal(result.cold.locks, true);
    const restored = new Map(result.cold.intents).get(result.replacement.id);
    assert.deepEqual(restored.descriptor, result.replacement.descriptor); assert.equal(restored.timestamp, result.replacement.timestamp);
    await cold.client.evaluate("(async()=>{delete navigator.onLine;const m=await import('/tests/mocks/firebase-firestore.js');m.__resetMockFirestoreBehavior();await appOutboxFixture.replay()})()");
    result.recovered = await snapshot(cold);
    assert.equal(new Map(result.recovered.acks).get(result.replacement.id), 'accepted'); assert.equal(new Map(result.recovered.acks).get('old-conflict'), 'resolved'); assert.equal(result.recovered.pending, 0); assert.equal(result.recovered.target, '5');
    result.finalRevision = await cold.client.evaluate(`(async()=>{const s=(await import('/tests/mocks/firebase-state.js')).__firestoreState;return s.documents.get('${pref}').preferencesRevision})()`); assert.equal(result.finalRevision, 7);
    const attempts = await cold.client.evaluate("import('/tests/mocks/firebase-firestore.js').then(m=>m.__getMockTransactionAttempts())"); await cold.client.evaluate('appOutboxFixture.replay()');
    assert.equal(await cold.client.evaluate("import('/tests/mocks/firebase-firestore.js').then(m=>m.__getMockTransactionAttempts())"), attempts);
    const screenshot = await cold.client.send('Page.captureScreenshot', { format: 'png' }); await fs.writeFile(path.join(output, 'resolved.png'), Buffer.from(screenshot.data, 'base64'));
    result.assertionsCompleted = true;
} catch (error) { result.primaryError = error.stack || error.message; }
finally {
    const cleanup = async (stage, action) => { try { await action(); event(stage); } catch (error) { cleanupErrors.push({ stage, message: error.message }); } };
    await cleanup('cleanup-owner', async () => { if (browser) await browser.owner.close(); else if (profile) await removeSmokeProfile(profile); if (negative) throw new Error('Injected cleanup failure after actual owner close'); });
    for (const page of connections) await cleanup('cleanup-connection', () => page.client.close());
    await cleanup('cleanup-server', async () => { if (server?.listening) { server.closeAllConnections(); await new Promise((resolve, reject) => server.close(error => error ? reject(error) : resolve())); } });
    result.serverClosed = !server?.listening; result.cleanupErrors = cleanupErrors; if (signal.aborted) result.primaryError ||= signal.reason.message;
    await fs.writeFile(path.join(output, 'trace.json'), `${JSON.stringify(trace, null, 2)}\n`);
    result.status = result.primaryError || cleanupErrors.length ? 'failed' : 'passed'; await fs.writeFile(path.join(output, 'result.json'), `${JSON.stringify(result, null, 2)}\n`);
}
console.log(JSON.stringify({ status: result.status, runId: result.runId, output, primaryError: result.primaryError, cleanupErrors }));
if (result.status !== 'passed') process.exitCode = 1;
