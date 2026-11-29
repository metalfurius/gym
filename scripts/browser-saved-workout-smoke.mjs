#!/usr/bin/env node
import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { execFile, execFileSync } from 'node:child_process';
import { promisify } from 'node:util';
import { fileURLToPath } from 'node:url';
import { openSmokeBrowser, removeSmokeProfile, waitForSmoke } from './browser-smoke-driver.mjs';
import { browserEvidenceDirectory } from './browser-fixture-runner.mjs';
import { buildBackupFixtureHtml } from './backup-fixture-html.mjs';
import { createSavedWorkoutRestFixture } from '../tests/fixtures/saved-workout-rest-fixture.js';
import { savedWorkoutDocument } from '../tests/fixtures/saved-workout-fixture.js';
import { encodeEditDocument } from '../js/utils/saved-workout-wire.js';

const ROOT = fileURLToPath(new URL('..', import.meta.url));
const output = browserEvidenceDirectory('saved-workout');
const bootstrap = `<script type="importmap">{"imports":{
"https://www.gstatic.com/firebasejs/11.6.1/firebase-app.js":"/tests/mocks/firebase-app.js",
"https://www.gstatic.com/firebasejs/11.6.1/firebase-auth.js":"/tests/mocks/firebase-auth.js",
"https://www.gstatic.com/firebasejs/11.6.1/firebase-firestore.js":"/tests/mocks/firebase-firestore.js"}}</script>
<script>
window.Chart=class { destroy() {} }; window.alert=()=>{}; window.confirm=()=>true;
Object.defineProperty(navigator,'serviceWorker',{value:{register:async()=>({scope:'/'})}});
const fixtureFetch=window.fetch.bind(window);
window.fetch=async(input,options)=>{
 const url=new URL(input,location);
 if(url.origin==='https://firestore.googleapis.com'){
   const response=await fixtureFetch('/fixture-rest'+url.pathname,options);
   if(options?.method==='POST'&&response.ok) await window.editFixture?.sync();
   return response;
 }
 if(url.origin!==location.origin) throw new Error('External network blocked by saved-edit fixture');
 return fixtureFetch(input,options);
};
</script>`;
const controls = `<script type="module">
import { __firestoreState } from '/tests/mocks/firebase-state.js';
import { getCurrentUser,setCurrentUser } from '/js/utils/auth-state.js';
import { beginAccountSession } from '/js/utils/account-scope.js';
import { savedWorkoutDisplay } from '/js/utils/saved-workout-overlays.js';
import { decodeEditDocument } from '/js/utils/saved-workout-wire.js';
import { offlineManager } from '/js/utils/offline-manager.js';
import { setLanguage } from '/js/i18n.js';
import { initSavedWorkoutApplication } from '/js/modules/saved-workout-application.js';
import { createEditPayload } from '/js/utils/saved-workout-wire.js';
let managed=new Set();
window.editFixture={
 queue:offlineManager,language:setLanguage,
 token(){getCurrentUser().getIdToken=async()=> 'synthetic-request-only';},
 account(uid){setCurrentUser({uid,getIdToken:async()=> 'synthetic-request-only'});beginAccountSession(uid);offlineManager.setActiveUser(uid);},
 async conflictBranches(){
   const app=initSavedWorkoutApplication();
   const {baseline}=await app.service.open('s1');
   const ids=[];
   for(const branch of ['A','B']){
     const operationId='edit-browser-copy-branch-'+branch+'-000000';
     const payload=createEditPayload(baseline,{userId:getCurrentUser().uid,sessionId:'s1',operationId,
       changes:[{field:'label',value:'Copy branch '+branch}]});
     const id=offlineManager.queueOperation(null,'Owned fixture branch',{
       id:operationId,descriptor:{type:'session.edit',payload}});
     await offlineManager.persistQueue();
     await offlineManager.markConflict(id,{code:'sync/conflict',message:'Owned synthetic branch'});
     ids.push(id);
   }
   await app.restore({announce:true});
   return ids;
 },
 async sync(){
   const records=await (await fixtureFetch('/fixture-state')).json();
   for(const key of managed) if(!records.some(record=>record.name.split('/documents/')[1]===key)) __firestoreState.documents.delete(key);
   managed=new Set();
   for(const raw of records){
     const key=raw.name.split('/documents/')[1];managed.add(key);
     const projected=savedWorkoutDisplay(decodeEditDocument(raw));
     __firestoreState.documents.set(key,Object.fromEntries(Object.keys(raw.fields).map(field=>[field,projected[field]])));
   }
 },
};
await editFixture.sync();editFixture.ready=true;
</script>`;

async function run() {
    await fs.mkdir(output, { recursive: true });
    const fixture = createSavedWorkoutRestFixture();
    // Three saved sessions support actual Progress chart/stat assertions. The
    // date is fixed for this run; no date field is editable by the app journey.
    const now = new Date();
    now.setUTCHours(10, 0, 0, 123);
    for (let index = 0; index < 3; index++) {
        const raw = encodeEditDocument(savedWorkoutDocument(fixture.uid, `s${index + 1}`));
        raw.fields.fecha.timestampValue = new Date(now.getTime() - index * 86_400_000).toISOString();
        if (index === 0) {
            const exercise = raw.fields.ejercicios.arrayValue.values[0].mapValue.fields;
            exercise.name = exercise.nombreEjercicio;
            exercise.type = exercise.tipoEjercicio;
            exercise.load_type = { stringValue: ' BODYWEIGHT ' };
            delete exercise.nombreEjercicio;
            delete exercise.tipoEjercicio;
            delete exercise.tipoCarga;
            const set = exercise.sets.arrayValue.values[0].mapValue.fields;
            set.totalWeight = { doubleValue: '77.5' };
            set.total_load = { doubleValue: '77.5' };
        }
        fixture.documents.set(raw.name, raw);
    }
    const original = fixture.session;
    const evidence = {
        status: 'running',
        startedAt: new Date().toISOString(),
        syntheticDataOnly: true,
        backend: 'loopback CAS fixture and Firebase SDK mocks; not live Firebase',
        nodeVersion: process.version,
        platform: process.platform,
        negativeCase: process.env.SAVED_EDIT_SMOKE_NEGATIVE_CASE || null,
        checkoutSha: execFileSync('git', ['rev-parse', 'HEAD'], { cwd: ROOT, encoding: 'utf8', timeout: 5_000 }).trim(),
        requests: [],
        stages: [],
    };
    const trace = [];
    const controller = new AbortController();
    const deadline = setTimeout(
        () => controller.abort(new Error('Saved-edit browser exceeded its 150-second deadline')),
        150_000
    );
    let browser;
    let profile;
    let failure;
    const server = createServer(async (request, response) => {
        try {
            const url = new URL(request.url, 'http://fixture');
            if (url.pathname === '/fixture-state') {
                response.writeHead(200, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' });
                response.end(JSON.stringify([...fixture.documents.values()]));
                return;
            }
            if (url.pathname.startsWith('/fixture-rest/')) {
                let body = '';
                for await (const bytes of request) {
                    body += bytes;
                    assert.ok(body.length < 2_000_000);
                }
                const result = fixture.handle(
                    `https://firestore.googleapis.com${url.pathname.slice('/fixture-rest'.length)}`,
                    { method: request.method, headers: { Authorization: request.headers.authorization }, body }
                );
                evidence.requests.push({
                    method: request.method,
                    path: url.pathname,
                    status: result.status,
                    at: new Date().toISOString(),
                });
                response.writeHead(result.status, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' });
                response.end(JSON.stringify(result.body));
                return;
            }
            const file = path.resolve(ROOT, `.${url.pathname === '/' ? '/index.html' : url.pathname}`);
            if (!file.startsWith(`${path.resolve(ROOT)}${path.sep}`)) {
                response.writeHead(403).end();
                return;
            }
            let body = await fs.readFile(file);
            const extension = path.extname(file);
            if (extension === '.html') {
                body = Buffer.from(buildBackupFixtureHtml(String(body), bootstrap, controls));
            }
            response.writeHead(200, {
                'Content-Type':
                    {
                        '.html': 'text/html',
                        '.js': 'application/javascript',
                        '.css': 'text/css',
                        '.json': 'application/json',
                    }[extension] || 'application/octet-stream',
                'Cache-Control': 'no-store',
                'Content-Security-Policy':
                    "default-src 'self' data: blob:; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; connect-src 'self'",
            });
            response.end(body);
        } catch (error) {
            response.writeHead(error.code === 'ENOENT' ? 404 : 500).end(error.message);
        }
    });
    const capture = async name => {
        const shot = await browser.client.send('Page.captureScreenshot', {
            format: 'png',
            captureBeyondViewport: false,
        });
        await fs.writeFile(path.join(output, `${name}.png`), Buffer.from(shot.data, 'base64'));
    };
    try {
        await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
        profile = await fs.mkdtemp(path.join(os.tmpdir(), 'gym-smoke-saved-edit-'));
        browser = await openSmokeBrowser(
            'chromium',
            `http://127.0.0.1:${server.address().port}/`,
            profile,
            event => trace.push(event),
            controller.signal
        );
        evidence.browserVersion = browser.version;
        const client = browser.client;
        const wait = expression => waitForSmoke(client, expression, controller.signal, 15_000);
        const key = async (name, modifiers = 0) => {
            const codes = {
                Enter: ['Enter', 13],
                Escape: ['Escape', 27],
                Tab: ['Tab', 9],
                a: ['KeyA', 65],
                ArrowUp: ['ArrowUp', 38],
                ArrowDown: ['ArrowDown', 40],
            };
            const [code, windowsVirtualKeyCode] = codes[name];
            for (const type of ['keyDown', 'keyUp']) {
                await client.send('Input.dispatchKeyEvent', {
                    type,
                    key: name,
                    code,
                    windowsVirtualKeyCode,
                    modifiers,
                    ...(name === 'Enter' && type === 'keyDown' ? { text: '\r', unmodifiedText: '\r' } : {}),
                });
            }
        };
        const press = async selector => {
            await client.evaluate(`document.querySelector(${JSON.stringify(selector)}).focus()`);
            await key('Enter');
        };
        const type = async (field, text, exerciseIndex = null) => {
            const selector = `[data-edit-field="${field}"]${exerciseIndex === null ? '' : `[data-exercise-index="${exerciseIndex}"]`}`;
            await client.evaluate(`document.querySelector(${JSON.stringify(selector)}).focus()`);
            await key('a', 2);
            await client.send('Input.insertText', { text });
        };
        const dialogOpen = 'document.getElementById("saved-workout-editor").open';
        const status = text =>
            `document.querySelector('[data-edit-status]').textContent.includes(${JSON.stringify(text)})`;
        const edit = async (pending = false) => {
            await press(
                pending
                    ? '#saved-workout-pending button[data-session-id="s1"]'
                    : '#history-list button[data-action="edit-session"][data-session-id="s1"]'
            );
            await wait(
                `${dialogOpen} && !document.querySelector('#saved-workout-editor form').getAttribute('aria-busy').includes('true')`
            );
        };
        const network = async offline => {
            await client.send('Network.emulateNetworkConditions', {
                offline,
                latency: 0,
                downloadThroughput: -1,
                uploadThroughput: -1,
            });
            await wait(`navigator.onLine === ${!offline}`);
        };
        const login = async () => {
            await wait('!!window.editFixture?.ready');
            await client.evaluate(
                `document.getElementById('auth-email').value='saved-edit@example.invalid'; document.getElementById('auth-password').value='synthetic-password'`
            );
            await press('#signup-email-btn');
            await wait('!document.getElementById("dashboard-view").classList.contains("hidden")');
            await client.evaluate('editFixture.token()');
            await press('#nav-history');
            await wait('document.querySelectorAll("#history-list li[data-session-id]").length===3');
        };
        await login();
        const initialCount = await client.evaluate('document.getElementById("daily-hub-month-count").textContent');
        await edit();
        await key('Tab');
        assert.equal(await client.evaluate('document.activeElement.dataset.editField'), 'notes');
        await key('Tab', 8);
        assert.equal(await client.evaluate('document.activeElement.dataset.editField'), 'label');
        await type('weight', '1.234', 0);
        await press('[data-edit-save]');
        await wait('document.activeElement.getAttribute("aria-invalid")==="true"');
        assert.equal(await client.evaluate('document.activeElement.dataset.editField'), 'weight');
        await type('weight', '-2,5', 0);
        await type('reps', '9', 0);
        await type('recordedDurationSeconds', '180', 1);
        await type('label', 'Edited one');
        if (evidence.negativeCase) {
            assert.equal(evidence.negativeCase, 'corrupt-unknown');
            fixture.mode = 'corrupt-unknown';
        }
        await press('[data-edit-save]');
        await wait(status('confirmados'));
        assert.equal(fixture.revision, 1);
        assert.equal(fixture.writes.filter(item => item.writes.length === 4).length, 1);
        assert.deepEqual(fixture.session.fields.unknown, original.fields.unknown, 'raw unknown fields changed');
        assert.deepEqual(fixture.session.fields.fecha, original.fields.fecha);
        assert.equal(fixture.session.name, original.name);
        const legacyExercise = fixture.session.fields.ejercicios.arrayValue.values[0].mapValue.fields;
        assert.equal(legacyExercise.name.stringValue, 'Pull up');
        assert.equal(legacyExercise.type.stringValue, 'strength');
        assert.equal(legacyExercise.load_type.stringValue, ' BODYWEIGHT ');
        for (const canonical of ['nombreEjercicio', 'tipoEjercicio', 'tipoCarga']) {
            assert.equal(Object.hasOwn(legacyExercise, canonical), false);
        }
        for (const alias of ['pesoTotal', 'totalWeight', 'total_load']) {
            assert.equal(legacyExercise.sets.arrayValue.values[0].mapValue.fields[alias].doubleValue, '70');
        }
        assert.equal(
            fixture.session.fields.ejercicios.arrayValue.values[0].mapValue.fields.sets.arrayValue.values[0].mapValue
                .fields.peso.doubleValue,
            '-2.5'
        );
        assert.equal(
            fixture.session.fields.ejercicios.arrayValue.values[1].mapValue.fields.duracionRegistradaSegundos
                .integerValue,
            '180'
        );
        assert.equal(
            fixture.session.fields.ejercicios.arrayValue.values[1].mapValue.fields.objetivoDuracion.stringValue,
            '20 min goal'
        );
        assert.ok(fixture.writes[0].writes[0].update.fields.unknown.mapValue.fields.negativeZero.doubleValue === '-0');
        await capture('online-es');
        await press('[data-edit-close]');
        await wait('document.activeElement.dataset.action==="edit-session"');
        await press('#nav-progress');
        await wait('document.getElementById("exercise-select").options.length>1');
        await client.evaluate(`(()=>{const exercise=document.getElementById('exercise-select');exercise.value=[...exercise.options].find(option=>option.value.includes('Pull')).value;
            document.getElementById('metric-select').value='reps';exercise.dispatchEvent(new Event('change'));})()`);
        await wait(
            'document.querySelectorAll("#progress-data-table tbody tr").length===3 && document.getElementById("progress-loading").classList.contains("hidden")'
        );
        assert.equal(
            await client.evaluate(
                'document.querySelector("#progress-data-table tbody tr:last-child td:last-child").textContent'
            ),
            '9'
        );
        await capture('progress-after-edit');
        await client.evaluate(`editFixture.language('en',{persist:false,apply:true})`);
        await press('#nav-history');
        await edit();
        await type('notes', 'Unsaved English draft');
        await key('Escape');
        await wait('!document.querySelector("[data-edit-discard]").hidden');
        assert.equal(await client.evaluate('document.activeElement.hasAttribute("data-edit-keep")'), true);
        await key('Enter');
        assert.equal(
            await client.evaluate('document.querySelector("[data-edit-field=notes]").value'),
            'Unsaved English draft'
        );
        await key('Escape');
        await press('[data-edit-confirm-discard]');
        await wait(`!${dialogOpen}`);
        evidence.stages.push({ name: 'online-es-en-keyboard-raw-progress', status: 'passed', count: 3 });

        await network(true);
        const postsBeforeOffline = fixture.writes.length;
        await edit();
        await type('label', 'Offline A');
        await type('weight', '-1.5', 0);
        await press('[data-edit-save]');
        await wait(status('waiting to sync'));
        await press('[data-edit-close]');
        await edit(true);
        await type('notes', 'Legacy note-only offline edit');
        await press('[data-edit-save]');
        await wait(status('waiting to sync'));
        await press('[data-edit-close]');
        await press('#history-list li[data-session-id="s1"] button[data-action="view-session"]');
        await wait('document.getElementById("session-detail-modal").style.display==="block"');
        assert.ok(
            await client.evaluate('document.getElementById("session-detail-exercises").textContent.includes("Pull up")')
        );
        assert.equal(
            await client.evaluate('document.querySelectorAll("#session-detail-exercises .sets-list li").length'),
            1
        );
        await client.evaluate('document.querySelector("#session-detail-modal .modal-close").click()');
        await edit(true);
        await type('label', 'Offline B');
        await type('reps', '7', 0);
        await press('[data-edit-save]');
        await wait(status('waiting to sync'));
        await press('[data-edit-close]');
        assert.equal(fixture.writes.length, postsBeforeOffline);
        assert.equal(
            await client.evaluate(
                'editFixture.queue.pendingOperations.filter(entry=>entry.descriptor.type==="session.edit").length'
            ),
            3
        );
        await press('#nav-progress');
        await wait('document.getElementById("exercise-select").options.length>1');
        await client.evaluate(`(()=>{const exercise=document.getElementById('exercise-select');exercise.value=[...exercise.options].find(option=>option.value.includes('Pull')).value;
            document.getElementById('metric-select').value='reps';exercise.dispatchEvent(new Event('change'));})()`);
        await wait(
            'document.querySelectorAll("#progress-data-table tbody tr").length===3 && document.getElementById("progress-loading").classList.contains("hidden")'
        );
        assert.equal(
            await client.evaluate(
                'document.querySelector("#progress-data-table tbody tr:last-child td:last-child").textContent'
            ),
            '7'
        );
        assert.ok(
            await client.evaluate(
                'document.getElementById("progress-data-status").textContent.includes("Edit pending")'
            )
        );
        const suggestions = await client.evaluate(
            `(async()=>{const {exerciseCache}=await import('/js/exercise-cache.js');return exerciseCache.getExerciseSuggestions('Pull up','two_hand','bodyweight');})()`
        );
        assert.equal(suggestions.pendingEdit, true);
        assert.equal(suggestions.suggestions.reps, 7);
        assert.equal(suggestions.suggestions.peso, -1.5);
        await press('#nav-dashboard');
        await wait('document.querySelector("#activity-calendar .day-cell.is-today")');
        assert.equal(
            await client.evaluate('document.getElementById("daily-hub-month-count").textContent'),
            initialCount
        );
        assert.ok(
            await client.evaluate(
                'document.querySelector("#activity-calendar .day-cell.is-today").classList.contains("level-2")'
            )
        );
        await press('#nav-history');
        await capture('offline-two-edits');
        const queuedBeforeReload = await client.evaluate(
            'editFixture.queue.pendingOperations.filter(entry=>entry.descriptor.type==="session.edit").map(({id,descriptor})=>({id,descriptor})).sort((a,b)=>a.id.localeCompare(b.id))'
        );
        fixture.mode = 'unavailable';
        await network(false);
        await client.send('Page.reload');
        await login();
        await wait('!document.getElementById("saved-workout-pending").hidden');
        await client.evaluate(`editFixture.language('en',{persist:false,apply:true})`);
        assert.equal(
            await client.evaluate(
                'document.querySelector("#history-list li[data-session-id=s1] .session-name").textContent'
            ),
            'Offline B'
        );
        assert.equal(
            await client.evaluate(
                'editFixture.queue.pendingOperations.filter(entry=>entry.descriptor.type==="session.edit").length'
            ),
            3
        );
        await capture('cold-reload-rest-unavailable');
        // Auth restoration can already be replaying against the unavailable
        // fixture. Settle that attempt before changing availability; otherwise
        // the explicit recovery call only joins its existing processingPromise.
        await wait('!editFixture.queue.processingPromise && !editFixture.queue.isProcessing');
        assert.deepEqual(await client.evaluate(
            'editFixture.queue.pendingOperations.filter(entry=>entry.descriptor.type==="session.edit").map(({id,descriptor})=>({id,descriptor})).sort((a,b)=>a.id.localeCompare(b.id))'
        ), queuedBeforeReload);
        assert.equal(fixture.revision, 1);
        assert.equal(fixture.writes.length, postsBeforeOffline);
        evidence.stages.push({ name: 'unavailable-restoration-settled-with-three-immutable-edits',
            status: 'passed', revision: 1, pendingCount: 3 });
        fixture.mode = 'normal';
        await client.evaluate('editFixture.queue.processPendingOperations()');
        await wait('editFixture.queue.pendingOperations.length===0');
        await wait(
            'document.querySelector("#history-list li[data-session-id=s1] .session-name").textContent==="Offline B"'
        );
        assert.equal(fixture.revision, 4);
        assert.equal(
            fixture.session.fields.ejercicios.arrayValue.values[0].mapValue.fields.sets.arrayValue.values[0].mapValue
                .fields.reps.integerValue,
            '7'
        );
        assert.equal(
            await client.evaluate('document.getElementById("daily-hub-month-count").textContent'),
            initialCount
        );
        assert.equal(await client.evaluate('document.querySelectorAll("#history-list li[data-session-id]").length'), 3);
        evidence.stages.push({
            name: 'native-offline-cold-reload-reconnect-three-immutable-edits-with-legacy-note-only',
            status: 'passed',
            backendDuringReload: 'unavailable',
            revision: 4,
        });

        await network(true);
        await edit();
        await type('label', 'Concurrent local draft');
        await press('[data-edit-save]');
        await wait(status('waiting to sync'));
        await press('[data-edit-close]');
        const oldOperationId = await client.evaluate(
            'editFixture.queue.pendingOperations.find(entry=>entry.descriptor.type==="session.edit").descriptor.payload.operationId'
        );
        fixture.remote({ label: 'Concurrent remote', notes: 'Unrelated remote notes' });
        await network(false);
        await client.evaluate('editFixture.sync()');
        await client.evaluate('editFixture.queue.processPendingOperations()');
        await wait('editFixture.queue.pendingOperations.some(entry=>entry.status==="conflict")');
        await edit(true);
        await wait(status('concurrent'));
        await press('[data-edit-review]');
        await wait(status('Compare the server'));
        assert.ok(
            await client.evaluate(
                'document.querySelector("[data-edit-comparison]").textContent.includes("Concurrent remote")'
            )
        );
        assert.equal(
            await client.evaluate('document.querySelector("[data-edit-field=notes]").value'),
            'Unrelated remote notes'
        );
        await capture('conflict-en');
        await press('[data-edit-save]');
        await wait(status('acknowledged'));
        await press('[data-edit-close]');
        assert.equal(fixture.session.fields.nombreEntrenamiento.stringValue, 'Concurrent local draft');
        assert.equal(fixture.session.fields.notas.stringValue, 'Unrelated remote notes');
        const oldReceipt = [...fixture.documents.values()].find(
            document => document.fields.operationId?.stringValue === oldOperationId
        );
        assert.equal(oldReceipt.fields.status.stringValue, 'conflict');
        assert.equal(fixture.revision, 6);

        await network(true);
        const copyBranches = await client.evaluate('editFixture.conflictBranches()');
        await edit(true);
        const copied = () => client.evaluate('JSON.parse(document.querySelector("[data-edit-draft]").value)');
        const selectBranch = async keyName => {
            await client.evaluate('document.querySelector("[data-edit-comparison] select").focus()');
            await key(keyName);
        };
        await press('[data-edit-copy]');
        assert.equal((await copied()).fields.nombreEntrenamiento.stringValue, 'Copy branch B');
        await selectBranch('ArrowUp');
        await wait('document.querySelector("[data-edit-field=label]").value==="Copy branch A"');
        await press('[data-edit-copy]');
        assert.equal((await copied()).fields.nombreEntrenamiento.stringValue, 'Copy branch A');
        assert.equal(
            await client.evaluate('document.querySelector("[data-edit-draft]").dataset.operationId'),
            copyBranches[0]
        );
        await type('notes', 'Unsaved selected branch A');
        await press('[data-edit-copy]');
        const typedCopy = await copied();
        assert.equal(typedCopy.document.fields.nombreEntrenamiento.stringValue, 'Copy branch A');
        assert.equal(typedCopy.sourceOperationId, copyBranches[0]);
        assert.deepEqual(typedCopy.changes, [{ field: 'notes', value: 'Unsaved selected branch A' }]);
        await selectBranch('ArrowDown');
        await wait('!document.querySelector("[data-edit-discard]").hidden');
        await press('[data-edit-keep]');
        assert.equal(
            await client.evaluate('document.querySelector("[data-edit-field=notes]").value'),
            'Unsaved selected branch A'
        );
        await selectBranch('ArrowDown');
        await press('[data-edit-confirm-discard]');
        await wait('document.querySelector("[data-edit-field=label]").value==="Copy branch B"');
        await press('[data-edit-copy]');
        assert.equal((await copied()).fields.nombreEntrenamiento.stringValue, 'Copy branch B');
        await capture('selected-branch-copy-and-dirty-switch');
        await network(false);
        await press('[data-edit-discard-pending]');
        await wait(status('Previous drafts discarded'));
        await press('[data-edit-close]');
        assert.equal(await client.evaluate('editFixture.queue.pendingOperations.length'), 0);
        assert.equal(fixture.revision, 6);
        assert.equal(fixture.session.fields.nombreEntrenamiento.stringValue, 'Concurrent local draft');
        evidence.stages.push({
            name: 'native-selected-branch-copy-and-dirty-switch',
            status: 'passed',
            operationIds: copyBranches,
        });

        await network(true);
        await edit();
        await type('notes', 'Deleted record retained draft');
        await press('[data-edit-save]');
        await wait(status('waiting to sync'));
        await press('[data-edit-close]');
        fixture.remote({ remove: true });
        await network(false);
        await client.evaluate('editFixture.sync()');
        await client.evaluate('editFixture.queue.processPendingOperations()');
        await wait('editFixture.queue.pendingOperations.some(entry=>entry.status==="conflict")');
        await edit(true);
        await press('[data-edit-review]');
        await wait(status('will not be recreated'));
        assert.equal(await client.evaluate('document.querySelector("[data-edit-save]").disabled'), true);
        assert.equal(fixture.session, null);
        await press('[data-edit-copy]');
        assert.ok(
            await client.evaluate(
                'document.querySelector("[data-edit-draft]").value.includes("Deleted record retained draft")'
            )
        );
        assert.equal(await client.evaluate('document.querySelector("[data-edit-draft]").selectionStart'), 0);
        await capture('deleted-draft-en');
        await client.evaluate(`editFixture.account('other-owner');editFixture.account('mock-user-1')`);
        assert.equal(await client.evaluate(dialogOpen), false);
        assert.equal(await client.evaluate('document.querySelector("[data-edit-draft]").value'), '');
        evidence.stages.push({
            name: 'concurrent-resolution-fresh-operation-deleted-draft-aba',
            status: 'passed',
            oldOperationId,
            deletionNeverRecreated: true,
        });
        evidence.keyboard = {
            nativeTabOrder: true,
            nativeEscapeDiscard: true,
            submitEnter: true,
            focusReturnedToReplacedHistoryButton: true,
            languages: ['es', 'en'],
        };
        evidence.raw = {
            oneAtomicCommitPerSave: true,
            negativeZeroInActualPost: true,
            unknownInt64SpecialsTimestampAliasesGoalsPreserved: true,
        };
    } catch (error) {
        failure = error;
        evidence.error = error.stack || error.message;
        if (error.browserDiagnostics) evidence.browserProcess = error.browserDiagnostics;
        if (browser) {
            try {
                evidence.failurePage = await browser.client.evaluate(
                    '({url:location.href,text:document.body.innerText})'
                );
                await capture('failure');
            } catch (captureError) {
                evidence.captureError = captureError.message;
            }
        }
    } finally {
        try {
            if (browser) await browser.owner.close();
            else if (profile) await removeSmokeProfile(profile);
        } catch (error) {
            failure ||= error;
            evidence.cleanupError = error.message;
        }
        server.closeAllConnections();
        await new Promise(resolve => server.close(resolve));
        clearTimeout(deadline);
        if (controller.signal.aborted) failure ||= controller.signal.reason;
        evidence.status = failure ? 'failed' : 'passed';
        evidence.completedAt = new Date().toISOString();
        evidence.commitCount = fixture.writes.length;
        await fs.writeFile(
            path.join(output, 'trace.json'),
            `${JSON.stringify(trace, (key, value) => (/authorization|cookie/i.test(key) ? '[redacted]' : value), 2)}\n`
        );
        await fs.writeFile(path.join(output, 'evidence.json'), `${JSON.stringify(evidence, null, 2)}\n`);
    }
    if (failure) throw failure;
    console.log(`[saved-workout-browser] passed; artifacts: ${output}`);
}
async function verifyNegative() {
    const directory = path.join(output, 'negative');
    let code = 0;
    try {
        await promisify(execFile)(process.execPath, [fileURLToPath(import.meta.url)], {
            cwd: ROOT,
            env: {
                ...process.env,
                SAVED_EDIT_SMOKE_NEGATIVE_CASE: 'corrupt-unknown',
                BROWSER_SMOKE_EVIDENCE_DIR: directory,
            },
            timeout: 175_000,
        });
    } catch (error) {
        code = error.code;
    }
    assert.equal(code, 1, 'real negative runner must exit 1');
    const evidence = JSON.parse(await fs.readFile(path.join(directory, 'evidence.json'), 'utf8'));
    assert.equal(evidence.status, 'failed');
    assert.match(evidence.error, /raw unknown fields changed/);
    await fs.access(path.join(directory, 'failure.png'));
    await fs.access(path.join(directory, 'trace.json'));
    console.log('[saved-workout-negative] real runner exit 1 and failed JSON/PNG/trace confirmed');
}
(process.argv.includes('--verify-negative') ? verifyNegative() : run()).catch(error => {
    console.error(`[saved-workout-browser] ${error.stack || error.message}`);
    process.exitCode = 1;
});
