import fs from 'node:fs/promises';
import assert from 'node:assert/strict';
import { withOwnedPwa, uid, log } from './owned-pwa.mjs';

const directory = 'C:/tmp/gym-pwa-retained-v6-920e146d-ec37-4fe5-a821-636239236594-qa';
const spec = JSON.parse(await fs.readFile(directory + '/fixture-spec.json', 'utf8'));
let credentials;
try { credentials = JSON.parse(process.env.GYM_PWA_QA_CREDENTIALS_JSON); }
catch { throw Error('Dedicated PWA credentials JSON required'); }
delete process.env.GYM_PWA_QA_CREDENTIALS_JSON;
assert(typeof credentials.email === 'string' && typeof credentials.password === 'string', 'Dedicated credentials required');
const ownerExpression = `(async()=>{const {getCurrentUser}=await import('./js/auth.js');return getCurrentUser()?.uid||null})()`;
try {
    await withOwnedPwa(directory + '/setup-attempt3-result.json', async ctx => {
        const { record } = ctx;
        Object.assign(record, { fixtureId: spec.id, sourceSha: spec.baseSource, baselineRevision: spec.baseRevision,
            newFixture: true, replacesNoHistoricalResult: true });
        record.initial = await ctx.snapshot();
        assert.equal(record.initial.revision, 'v2.8.6');
        assert.equal(record.initial.standalone, true);
        assert.equal(record.initial.online, true);
        assert.equal(record.initial.ownedDraft, null);
        assert.equal(record.initial.legacyDraft, null);
        log('installed-v6-standalone-ready-before-auth');
        record.authBefore = await ctx.evaluate(`(async()=>{const {auth}=await import('./js/firebase-config.js');const {onAuthStateChanged}=await import('https://www.gstatic.com/firebasejs/11.6.1/firebase-auth.js');let stop;const owner=await new Promise(resolve=>{stop=onAuthStateChanged(auth,user=>resolve(user?.uid||null))});stop?.();return {initialized:true,ownerId:owner};})()`);
        await ctx.wait(`(()=>{const e=document.getElementById('auth-email');return !!e&&e.getClientRects().length>0&&!e.disabled})()`, Boolean, 'public-login-ready');
        // Values pass only through this process and its private inherited CDP pipe.
        // No command arguments, telemetry, request bodies or login values are recorded.
        await ctx.evaluate(`(()=>{const value=${JSON.stringify(credentials)};for(const [id,text] of [['auth-email',value.email],['auth-password',value.password]]){const e=document.getElementById(id);e.value=text;e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));}})()`);
        log('public-login-fields-filled');
        await ctx.click('#login-email-btn');
        log('public-login-submitted');
        await ctx.wait(ownerExpression, value => value === uid, 'fixed-test-owner');
        credentials.password = ''; credentials.email = '';
        await ctx.wait(`(()=>{const e=document.getElementById('day-select');return !document.getElementById('dashboard-view').classList.contains('hidden')&&!!e&&[...e.options].some(option=>option.value===${JSON.stringify(spec.routineId)})})()`, Boolean, 'owned-verified-routine-visible');
        record.serverBefore = await ctx.evaluate(`(async()=>{
            const {getCurrentUser}=await import('./js/auth.js');if(getCurrentUser()?.uid!==${JSON.stringify(uid)})throw Error('Unexpected owner');
            const {db}=await import('./js/firebase-config.js');
            const {collection,doc,getDocsFromServer,getDocFromServer}=await import('https://www.gstatic.com/firebasejs/11.6.1/firebase-firestore.js');
            const sessions=await getDocsFromServer(collection(db,'users',${JSON.stringify(uid)},'sesiones_entrenamiento'));
            const routine=await getDocFromServer(doc(db,'users',${JSON.stringify(uid)},'routines',${JSON.stringify(spec.routineId)}));
            const revision=await getDocFromServer(doc(db,'users',${JSON.stringify(uid)},'app_data','session_revision'));
            return {sessionIds:sessions.docs.map(item=>item.id),sessionsFromCache:sessions.metadata.fromCache,
                routineExists:routine.exists(),routineFromCache:routine.metadata.fromCache,routineId:routine.id,
                sessionRevision:revision.exists()?revision.data():null,revisionFromCache:revision.metadata.fromCache};
        })()`);
        assert.deepEqual(record.serverBefore.sessionIds, []);
        assert.equal(record.serverBefore.sessionsFromCache, false);
        assert.equal(record.serverBefore.routineExists, true);
        assert.equal(record.serverBefore.routineFromCache, false);
        log('new-v6-installed-owner-and-routine-verified');
        await ctx.evaluate(`(()=>{const e=document.getElementById('day-select');e.value=${JSON.stringify(spec.routineId)};e.dispatchEvent(new Event('change',{bubbles:true}));})()`);
        await ctx.click('#start-session-btn');
        await ctx.wait(`!document.getElementById('session-view').classList.contains('hidden')&&!!document.querySelector('input[name="weight-0-2"]')`, Boolean, 'three-set-capture-visible');
        for (const { name, value } of spec.values) {
            await ctx.evaluate(`(()=>{const e=document.querySelector('[name="'+${JSON.stringify(name)}+'"]');if(!e||e.disabled)throw Error('Capture control unavailable');e.value=${JSON.stringify(value)};e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));})()`);
        }
        record.formValues = await ctx.formValues();
        assert.deepEqual(record.formValues, spec.values);
        record.final = await ctx.snapshot();
        const draft = record.final.ownedDraft || record.final.legacyDraft;
        assert.equal(draft.ownerId, uid);
        assert.equal(draft.routineId, spec.routineId);
        assert(typeof draft.captureId === 'string' && draft.captureId.length > 0);
        assert.equal(draft.data.pesoUsuario, 76.2);
        assert.equal(draft.data.ejercicios[0].notasEjercicio, spec.values.at(-1).value);
        record.baselineDraft = draft;
        record.captureId = draft.captureId;
        record.ownerId = uid;
        record.noSaveAction = true;
        record.queue = await ctx.evaluate(`(async()=>{const {offlineManager:q}=await import('./js/utils/offline-manager.js');const state=await q.outbox.read();return {pending:q.getPendingCount(),verified:q.queueViewVerified,ownedWriteIntents:state.entries.filter(entry=>entry.descriptor?.payload?.userId===${JSON.stringify(uid)}&&['session.save','quicklog.save','session.delete'].includes(entry.descriptor.type)).map(entry=>entry.id)}})()`);
        assert.deepEqual(record.queue.ownedWriteIntents, []);
        const clip = await ctx.evaluate(`(()=>{const r=document.getElementById('session-view').getBoundingClientRect();return {x:r.x+scrollX,y:r.y+scrollY,width:r.width,height:r.height,scale:1}})()`);
        const png = await ctx.call('Page.captureScreenshot', { format: 'png', captureBeyondViewport: true, clip });
        await fs.writeFile(directory + '/installed-v6-new-workout.png', Buffer.from(png.data, 'base64'), { flag: 'wx' });
        log('new-v6-workout-baseline-retained-without-saving');
    }, { initialOffline: false, install: false });
} finally {
    credentials.password = ''; credentials.email = '';
}
