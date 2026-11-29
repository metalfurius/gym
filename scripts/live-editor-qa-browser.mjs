import assert from 'node:assert/strict';
import { QaBrowser } from './live-sync-qa-browser.mjs';
import { javascriptLiteral } from './javascript-literal.mjs';
import { until } from './live-sync-qa-protocol.mjs';
import {
    PROJECT,
    PRIMARY_UID,
    OTHER_UID,
    hash,
    number,
    exercise,
    set,
    rawId,
    assertWarmBudget,
    telemetryDelta,
} from './live-editor-qa-protocol.mjs';

const dialog = '#saved-workout-editor';
const fieldSelector = ({ field, exerciseIndex, setIndex }) =>
    `${dialog} [data-edit-field="${field}"]` +
    (Number.isInteger(exerciseIndex) ? `[data-exercise-index="${exerciseIndex}"]` : '') +
    (Number.isInteger(setIndex) ? `[data-set-index="${setIndex}"]` : '');
export { fieldSelector };

export class EditorBrowser extends QaBrowser {
    async login(account) {
        let stage = 'initial-auth-state';
        try {
            // The HTML auth view is initially visible. Settle the real SDK's
            // initial observer before it can reset fields that QA just filled.
            await this.waitPage(
                `(async()=>{await import('./js/auth.js');const {auth}=await import('./js/firebase-config.js');
                if(auth.app.options.projectId!==${javascriptLiteral(PROJECT)})throw Error('QA_BROWSER_PROJECT_MISMATCH');
                await auth.authStateReady();return true;})()`,
                'editor-initial-auth-state-ready'
            );
            stage = 'public-login';
            await super.login(account);
        } catch (error) {
            await this.authFailureDiagnostic(stage);
            throw error;
        }
    }
    async authFailureDiagnostic(stage) {
        const entry = {
            at: new Date().toISOString(),
            method: 'EditorQa.authFailureDiagnostic',
            stage: ['initial-auth-state', 'public-login'].includes(stage) ? stage : 'unknown',
        };
        try {
            const observed = await this.client.evaluate(
                `(async()=>{const {auth}=await import('./js/firebase-config.js');
                const {getCurrentUser}=await import('./js/utils/auth-state.js');
                const owner=uid=>!uid?'none':uid===${javascriptLiteral(PRIMARY_UID)}?'primary':uid===${javascriptLiteral(OTHER_UID)}?'other':'unexpected';
                const visible=id=>{const e=document.getElementById(id);return !!e&&!e.classList.contains('hidden');};
                return {sdkOwner:owner(auth.currentUser?.uid),appOwner:owner(getCurrentUser()?.uid),
                    projectMatches:auth.app.options.projectId===${javascriptLiteral(PROJECT)},
                    authVisible:visible('auth-view'),dashboardVisible:visible('dashboard-view'),
                    authErrorPresent:!!document.getElementById('auth-error')?.textContent?.trim(),
                    loginIdentifierPresent:!!document.getElementById('auth-email')?.value,
                    loginSecretPresent:!!document.getElementById('auth-password')?.value,
                    loginDisabled:!!document.getElementById('login-email-btn')?.disabled,
                    online:navigator.onLine,readyState:document.readyState};})()`
            );
            const owners = ['none', 'primary', 'other', 'unexpected'];
            entry.status = 'available';
            for (const key of ['sdkOwner', 'appOwner']) {
                entry[key] = owners.includes(observed?.[key]) ? observed[key] : 'unavailable';
            }
            for (const key of ['projectMatches', 'authVisible', 'dashboardVisible', 'authErrorPresent',
                'loginIdentifierPresent', 'loginSecretPresent', 'loginDisabled', 'online']) {
                entry[key] = observed?.[key] === true;
            }
            entry.readyState = ['loading', 'interactive', 'complete'].includes(observed?.readyState)
                ? observed.readyState : 'unavailable';
        } catch {
            // No exception, console, DOM text, URL, headers or account values.
            entry.status = 'unavailable';
        }
        this.trace.push(entry);
    }
    async failureObservation(plan) {
        // Use the already reviewed full queue metadata (all operation types),
        // before teardown can erase the state that made a public step fail.
        const result = { status: 'available', ui: await this.snapshot() };
        try {
            const form = await this.client.evaluate(
                `(async()=>{const m=await import('./js/modules/session-manager.js');
                if(!${javascriptLiteral([plan.routineId, plan.suggestionRoutineId])}.includes(m.getCurrentRoutineForSession()?.id))return {ownedRoutine:false};
                const d=m.getSessionFormData();const es=d.ejercicios||[];
                const missing=k=>es.filter(e=>Object.hasOwn(e,k)&&e[k]===undefined).length;
                return {ownedRoutine:true,validationValid:d.validation?.isValid===true,
                    validationErrorCount:d.validation?.errors?.length||0,exerciseCount:es.length,
                    undefinedSetGoals:missing('objetivoSets'),undefinedRepGoals:missing('objetivoReps'),
                    undefinedDurationGoals:missing('objetivoDuracion')};})()`
            );
            const count = value => Number.isSafeInteger(value) && value >= 0 && value <= 10000 ? value : null;
            result.captureForm = {
                status: 'available',
                ownedRoutine: form?.ownedRoutine === true,
                validationValid: form?.validationValid === true,
            };
            for (const key of ['validationErrorCount', 'exerciseCount', 'undefinedSetGoals',
                'undefinedRepGoals', 'undefinedDurationGoals']) result.captureForm[key] = count(form?.[key]);
        } catch {
            result.captureForm = { status: 'unavailable' };
        }
        return result;
    }
    async key(name, modifiers = 0) {
        const keys = {
            Enter: ['Enter', 13],
            Escape: ['Escape', 27],
            Tab: ['Tab', 9],
            a: ['KeyA', 65],
            c: ['KeyC', 67],
        };
        assert(keys[name], 'EDITOR_QA_FIXED_KEY_REQUIRED');
        const [code, windowsVirtualKeyCode] = keys[name];
        for (const type of ['keyDown', 'keyUp']) {
            await this.client.send('Input.dispatchKeyEvent', {
                type,
                key: name,
                code,
                windowsVirtualKeyCode,
                modifiers,
                ...(name === 'Enter' && type === 'keyDown' ? { text: '\r', unmodifiedText: '\r' } : {}),
            });
        }
    }
    async press(selector) {
        await this.waitPage(
            `(()=>{const e=document.querySelector(${javascriptLiteral(selector)});return e&&!e.disabled&&e.getClientRects().length>0})()`,
            'keyboard-control-ready:' + selector
        );
        await this.client.evaluate(`document.querySelector(${javascriptLiteral(selector)}).focus()`);
        await this.key('Enter');
    }
    async selectRoutine(id) {
        assert(typeof id === 'string' && id.length > 0, 'EDITOR_QA_ROUTINE_ID_REQUIRED');
        await this.waitPage(
            `(()=>{const e=document.getElementById('day-select');return e&&!e.disabled&&[...e.options].some(o=>o.value===${javascriptLiteral(id)}&&!o.disabled)})()`,
            'owned-routine-option-ready:' + id
        );
        await this.field('#day-select', id);
        await this.waitPage(
            `document.getElementById('day-select').value===${javascriptLiteral(id)}&&!document.getElementById('start-session-btn').disabled`,
            'owned-routine-selection-applied:' + id
        );
    }
    async type(change) {
        const selector = fieldSelector(change);
        await this.waitPage(
            `!!document.querySelector(${javascriptLiteral(selector)})&&!document.querySelector(${javascriptLiteral(selector)}).disabled`,
            'editor-field-ready'
        );
        await this.client.evaluate(`document.querySelector(${javascriptLiteral(selector)}).focus()`);
        await this.key('a', 2);
        await this.client.send('Input.insertText', { text: String(change.value) });
    }
    async status(key) {
        return this.waitPage(
            `(async()=>{const {t}=await import('./js/i18n.js');return document.querySelector('[data-edit-status]').textContent===t(${javascriptLiteral(key)})})()`,
            key
        );
    }
    async state() {
        return this.client.evaluate(`({open:document.getElementById('saved-workout-editor').open,
            status:document.querySelector('[data-edit-status]').textContent,context:document.querySelector('[data-edit-context]').textContent,
            saveDisabled:document.querySelector('[data-edit-save]').disabled,focus:document.activeElement?.dataset.editField||document.activeElement?.dataset.action||document.activeElement?.id,
            copyOperation:document.querySelector('[data-edit-draft]').dataset.operationId||null,
            fields:[...document.querySelectorAll('[data-edit-field]')].map(e=>({field:e.dataset.editField,exerciseIndex:e.dataset.exerciseIndex,setIndex:e.dataset.setIndex,value:e.value,invalid:e.getAttribute('aria-invalid'),describedBy:e.getAttribute('aria-describedby')}))})`);
    }
    async queueState() {
        const common = await this.snapshot();
        const extra = await this.client
            .evaluate(`(async()=>{const {offlineManager:q}=await import('./js/utils/offline-manager.js');
            const {getCurrentUser}=await import('./js/utils/auth-state.js'); const uid=getCurrentUser()?.uid;
            const filter=e=>e.descriptor?.type==='session.edit'&&e.descriptor.payload?.userId===${javascriptLiteral(PRIMARY_UID)};
            const known=new Map([...q.knownIntents,...q.pendingOperations.map(e=>[e.id,e])]);
            return {owner:uid===${javascriptLiteral(PRIMARY_UID)}?'primary':uid===${javascriptLiteral(OTHER_UID)}?'other':null,
                pending:q.pendingOperations.filter(filter),known:[...known.values()].filter(filter)};})()`);
        return { ...common, ...extra };
    }
    async waitEdits(check, label) {
        return until(
            async () => {
                const value = await this.queueState();
                return check(value) && value;
            },
            { signal: this.signal, label }
        );
    }
    async newEdit(prior) {
        return this.waitEdits(
            state =>
                state.known.filter(entry => !prior.includes(entry.id)).length === 1 &&
                !state.staged &&
                !state.unknown &&
                !state.pendingAcks,
            'one-immutable-edit'
        ).then(state => state.known.find(entry => !prior.includes(entry.id)));
    }
    async locate(id, pending = false) {
        assert(/^[a-zA-Z0-9_-]+$/.test(id), 'EDITOR_QA_ID_REQUIRED');
        assert(!(await this.state()).open, 'EDITOR_QA_UNSAVED_DIALOG_NAVIGATION');
        await this.historyIds();
        if (pending) {
            await this.waitPage(
                `!!document.querySelector(${javascriptLiteral(`#saved-workout-pending button[data-session-id="${id}"]`)})`,
                'owned-pending-draft-visible'
            );
            return;
        }
        for (let page = 0; page < 30; page++) {
            const ids = await this.client.evaluate(
                '[...document.querySelectorAll("#history-list li[data-session-id]")].map(e=>e.dataset.sessionId)'
            );
            if (ids.includes(id)) return;
            assert(
                !(await this.client.evaluate('document.getElementById("history-next-page-btn").disabled')),
                'EDITOR_QA_HISTORY_ID_MISSING'
            );
            await this.press('#history-next-page-btn');
            await this.waitPage(
                `document.getElementById('history-loading').classList.contains('hidden')&&!document.querySelector(${javascriptLiteral(`#history-list li[data-session-id="${ids[0]}"]`)})`,
                'editor-history-next'
            );
        }
        throw new Error('EDITOR_QA_HISTORY_PAGE_LIMIT');
    }
    async open(id, pending = false) {
        await this.assertOwner();
        await this.locate(id, pending);
        await this.press(
            pending
                ? `#saved-workout-pending button[data-session-id="${id}"]`
                : `#history-list button[data-action="edit-session"][data-session-id="${id}"]`
        );
        await this.waitPage(
            'document.getElementById("saved-workout-editor").open&&document.querySelector("#saved-workout-editor form").getAttribute("aria-busy")==="false"',
            'editor-loaded'
        );
        const state = await this.state();
        assert(state.context.includes(id), 'EDITOR_QA_WRONG_EDITOR_ID');
        return state;
    }
    async copy() {
        const marker = 'gym-editor-qa-clipboard:' + this.runId;
        assert(/^[a-f\d-]{36}$/.test(this.runId || ''), 'EDITOR_QA_CLIPBOARD_RUN_REQUIRED');
        await this.client.send('Browser.grantPermissions', {
            origin: new URL(this.url).origin,
            permissions: ['clipboardReadWrite', 'clipboardSanitizedWrite'],
        });
        // Never read a preexisting clipboard. Seed our own known UUID first;
        // the application exposes/selects text and the real native copy shortcut
        // performs the copy. Unexpected clipboard content is never returned.
        await this.client.evaluate(`navigator.clipboard.writeText(${javascriptLiteral(marker)})`);
        try {
            await this.press('[data-edit-copy]');
            const expected = await this.client.evaluate(
                `(()=>{const e=document.querySelector('[data-edit-draft]');if(e.hidden||document.activeElement!==e||e.selectionStart!==0||e.selectionEnd!==e.value.length)throw Error('EDITOR_QA_COPY_NOT_FOCUSED_SELECTED');return {value:JSON.parse(e.value),operationId:e.dataset.operationId||null,selected:true};})()`
            );
            await this.key('c', process.platform === 'darwin' ? 4 : 2);
            await this.waitPage(
                `(async()=>{const actual=await navigator.clipboard.readText();const expected=document.querySelector('[data-edit-draft]').value;if(actual===${javascriptLiteral(marker)})return false;if(actual.replace(/\\r\\n/g,'\\n')!==expected)throw Error('EDITOR_QA_CLIPBOARD_MISMATCH');return true})()`,
                'native-clipboard-equals-owned-draft'
            );
            return { ...expected, nativeClipboardVerified: true };
        } finally {
            await this.client.evaluate(`navigator.clipboard.writeText(${javascriptLiteral(marker)})`);
        }
    }
    async closeEditor(discard = false) {
        if (!(await this.state()).open) return;
        await this.press('[data-edit-close]');
        if (await this.client.evaluate('!document.querySelector("[data-edit-discard]").hidden')) {
            assert(discard, 'EDITOR_QA_UNEXPECTED_DIRTY_CLOSE');
            await this.press('[data-edit-confirm-discard]');
        }
        await this.waitPage('!document.getElementById("saved-workout-editor").open', 'editor-closed');
    }
    async submit(changes, expectedStatus) {
        await this.assertOwner();
        const prior = (await this.queueState()).known.map(entry => entry.id);
        for (const change of changes) await this.type(change);
        await this.press('[data-edit-save]');
        await this.status(expectedStatus);
        const state = await this.state(),
            entry = await this.newEdit(prior);
        assert(state.context.includes(entry.descriptor.payload.sessionId), 'EDITOR_QA_WRONG_SUBMITTED_SESSION');
        return { entry, state };
    }
    async keyboardValidation(id) {
        const language = await this.client.evaluate('document.documentElement.lang');
        assert.equal(language, this.role === 'A' ? 'es' : 'en', 'EDITOR_QA_LANGUAGE_NOT_APPLIED');
        await this.open(id);
        assert.equal((await this.state()).focus, 'label');
        await this.key('Tab');
        assert.equal((await this.state()).focus, 'notes');
        await this.key('Tab', 8);
        assert.equal((await this.state()).focus, 'label');
        const tests = [
            { field: 'weight', exerciseIndex: 0, setIndex: 0, value: '1.234' },
            { field: 'reps', exerciseIndex: 0, setIndex: 0, value: '8.5' },
            { field: 'recordedDurationSeconds', exerciseIndex: 1, value: '-1' },
        ];
        const original = await this.state();
        for (const bad of tests) {
            await this.type(bad);
            await this.press('[data-edit-save]');
            await this.waitPage(
                'document.activeElement.getAttribute("aria-invalid")==="true"',
                'linked-validation-focus'
            );
            await this.status(
                bad.field === 'weight'
                    ? 'edit.invalid_weight'
                    : bad.field === 'reps'
                        ? 'edit.invalid_reps'
                        : 'edit.invalid_duration'
            );
            const observed = await this.state(),
                item = observed.fields.find(item => item.invalid === 'true');
            assert.equal(item.field, bad.field);
            assert.equal(observed.focus, bad.field);
            assert(
                await this.client.evaluate(
                    `!!document.getElementById(${javascriptLiteral(item.describedBy)})?.textContent`
                ),
                'EDITOR_QA_ERROR_NOT_LINKED'
            );
            const old = original.fields.find(
                item =>
                    item.field === bad.field &&
                    (item.exerciseIndex ?? '') === String(bad.exerciseIndex ?? '') &&
                    (item.setIndex ?? '') === String(bad.setIndex ?? '')
            );
            await this.type({ ...bad, value: old.value });
        }
        await this.type({ field: 'notes', value: 'Unsaved keyboard draft' });
        await this.key('Escape');
        await this.waitPage('!document.querySelector("[data-edit-discard]").hidden', 'explicit-discard-choice');
        assert(await this.client.evaluate('document.activeElement.hasAttribute("data-edit-keep")'));
        await this.key('Enter');
        assert.equal((await this.state()).fields.find(item => item.field === 'notes').value, 'Unsaved keyboard draft');
        await this.key('Escape');
        await this.press('[data-edit-confirm-discard]');
        await this.waitPage('!document.getElementById("saved-workout-editor").open', 'keyboard-discarded');
        assert.equal(await this.client.evaluate('document.activeElement.dataset.action'), 'edit-session');
        return { language, linkedErrors: tests.length, focusContainment: true, escapeKeepDiscard: true };
    }
    async telemetry() {
        return this.client
            .evaluate(`(async()=>{const {firebaseUsageTracker:t}=await import('./js/utils/firebase-usage-tracker.js');
            return {sessionStartedAt:t.state.sessionStartedAt,reads:t.state.reads,writes:t.state.writes,
                operations:t.state.operations.map(e=>({timestamp:e.timestamp,type:e.type,count:e.count,operation:e.operation}))};})()`);
    }
    async warmBudget() {
        // Observe each public render before pressing its navigation button.
        // Old visible values alone do not prove an asynchronous navigation has
        // completed, and a quiet timer would hide delayed reads from the budget.
        await this.settledNavigation('dashboard');
        await this.settledNavigation('history');
        await this.settledNavigation('dashboard');
        const before = await this.telemetry(),
            started = Date.now();
        const fetchedAtIso = await this.client.evaluate(
            "document.querySelector('#daily-hub-snapshot-status').dataset.fetchedAt"
        );
        for (const view of ['history', 'dashboard', 'manage-routines', 'dashboard']) {
            await this.settledNavigation(view);
        }
        const elapsedMs = Date.now() - started;
        const ageAtEndMs = Date.now() - Date.parse(fetchedAtIso);
        assert(elapsedMs < 25_000 && ageAtEndMs >= 0 && ageAtEndMs < 30_000, 'EDITOR_QA_FRESH_WINDOW_EXPIRED');
        return {
            fetchedAtIso,
            ageAtEndMs,
            elapsedMs,
            ...assertWarmBudget(telemetryDelta(before, await this.telemetry())),
        };
    }
    async settledNavigation(view) {
        const surfaces = {
            dashboard: [
                '#daily-hub-snapshot-status',
                "document.querySelector('#daily-hub-snapshot-status').dataset.cacheState==='fresh'&&!!document.querySelector('#daily-hub-snapshot-status').dataset.fetchedAt",
            ],
            history: ['#history-list', "document.querySelector('#history-loading').classList.contains('hidden')"],
            'manage-routines': [
                '#routine-list',
                "document.querySelector('#routines-loading').classList.contains('hidden')",
            ],
        };
        assert(surfaces[view], 'EDITOR_QA_FIXED_VIEW_REQUIRED');
        const [selector, ready] = surfaces[view];
        await this.client.evaluate(
            `(()=>{if(globalThis.__editorQaRender)throw Error('EDITOR_QA_RENDER_OBSERVER_LEAK');const node=document.querySelector(${javascriptLiteral(selector)});if(!node)throw Error('EDITOR_QA_RENDER_NODE_MISSING');const state={changed:false};state.observer=new MutationObserver(()=>{state.changed=true});state.observer.observe(node,{childList:true,subtree:true,attributes:true});globalThis.__editorQaRender=state;})()`
        );
        try {
            await this.press('#nav-' + view);
            await this.waitPage(`globalThis.__editorQaRender.changed&&(${ready})`, 'observed-' + view + '-render');
        } finally {
            await this.client.evaluate(
                'globalThis.__editorQaRender?.observer.disconnect();delete globalThis.__editorQaRender'
            );
        }
    }
    async coldEditProfile(expectedEntries) {
        assert.equal(this.offline, true);
        await this.waitPage('!!navigator.serviceWorker.controller', 'real-worker-before-cold');
        const before = await this.queueState(),
            hashes = expectedEntries.map(entry => [entry.id, hash(entry.descriptor.payload)]);
        await this.stop();
        this.clockScript = null;
        await this.start(true);
        await this.authenticated();
        const after = await this.waitEdits(
            state =>
                state.verified &&
                !state.online &&
                expectedEntries.every(entry => state.pending.some(item => item.id === entry.id)),
            'cold-owned-edit-restored'
        );
        for (const [id, value] of hashes) {
            assert.equal(
                hash(after.pending.find(entry => entry.id === id).descriptor.payload),
                value,
                'EDITOR_QA_COLD_INTENT_CHANGED'
            );
        }
        assert.equal(before.idbJournalHash, after.idbJournalHash, 'EDITOR_QA_NATIVE_JOURNAL_CHANGED_OFFLINE');
        assert(after.controller);
        return {
            intentHashes: hashes,
            nativeJournalHash: after.idbJournalHash,
            sameOwnedProfile: true,
            offlineBeforeNavigation: true,
            owner: after.owner,
            controller: after.controller,
        };
    }
    async captureDialog(phase) {
        const clip = await this.client.evaluate(
            `(()=>{const e=document.getElementById('saved-workout-editor');if(!e.open)throw Error('EDITOR_QA_CLIP_REQUIRES_DIALOG');const r=e.getBoundingClientRect();return {x:Math.max(0,r.x),y:Math.max(0,r.y),width:Math.min(innerWidth,r.right)-Math.max(0,r.x),height:Math.min(innerHeight,r.bottom)-Math.max(0,r.y),scale:1};})()`
        );
        assert(clip.width > 0 && clip.height > 0, 'EDITOR_QA_EMPTY_SCREENSHOT');
        const shot = await this.client.send('Page.captureScreenshot', {
            format: 'png',
            captureBeyondViewport: false,
            clip,
        });
        assert(shot.data.length < 3_000_000, 'EDITOR_QA_SCREENSHOT_LIMIT');
        return {
            phase,
            mimeType: 'image/png',
            clip,
            data: shot.data,
            privacy: 'editor dialog only; excludes credential header/login',
        };
    }
    async inspectDetail(raw) {
        const id = rawId(raw);
        await this.locate(id);
        await this.press(`#history-list li[data-session-id="${id}"] button[data-action="view-session"]`);
        await this.waitPage(
            'document.getElementById("session-detail-modal").getClientRects().length>0',
            'saved-detail-visible'
        );
        const value = await this.client
            .evaluate(`(()=>{const line=document.querySelector('#session-detail-exercises .sets-list li')?.cloneNode(true);line?.querySelector('.rest-time-badge')?.remove();return {label:document.getElementById('session-detail-title').textContent,
            text:document.getElementById('session-detail-exercises').textContent,firstSet:line?.textContent.trim(),date:document.getElementById('session-detail-date').textContent}})()`);
        assert.equal(value.label, raw.fields.nombreEntrenamiento.stringValue);
        const row = set(raw),
            weight = number(row.peso),
            reps = number(row.reps);
        const fields = exercise(raw),
            loadType = [fields.tipoCarga, fields.loadType, fields.load_type, fields.tipo_carga]
                .map(item => item?.stringValue?.trim().toLowerCase())
                .find(Boolean),
            total = row.pesoTotal ?? row.totalWeight;
        const expectedLine = await this.client.evaluate(
            `(async()=>{const{t}=await import('./js/i18n.js');return ${
                loadType === 'bodyweight'
                    ? `t('history.series_bodyweight',{index:1,extraLoad:${javascriptLiteral(weight > 0 ? '+' + weight : String(weight))}})${total ? `+t('history.total_weight',{total:${number(total)}})` : ''}+t('history.reps_suffix',{reps:${reps}})`
                    : `t('history.series_line',{index:1,weight:${weight},reps:${reps}})`
            };})()`
        );
        assert.equal(value.firstSet, expectedLine, 'EDITOR_QA_DETAIL_VALUES_OR_DERIVED_ALIAS');
        const measured = exercise(raw, 1)?.duracionRegistradaSegundos;
        if (measured) {
            const expectedDuration = await this.client.evaluate(
                `(async()=>{const{t}=await import('./js/i18n.js');return t('edit.recordedDurationSeconds')+': '+${number(measured)};})()`
            );
            assert(value.text.includes(expectedDuration), 'EDITOR_QA_DETAIL_MEASURED_DURATION');
        }
        const expectedDate = await this.client.evaluate(
            `(async()=>{const{formatDate}=await import('./js/ui.js');return formatDate(new Date(${javascriptLiteral(raw.fields.fecha.timestampValue)}));})()`
        );
        assert(value.date.includes(expectedDate), 'EDITOR_QA_DETAIL_DATE_CHANGED');
        await this.press('#session-detail-modal .modal-close');
        return { id, ...value };
    }
    async suggestions(plan, expected) {
        await this.press('#nav-dashboard');
        await this.selectRoutine(plan.suggestionRoutineId);
        await this.press('#start-session-btn');
        await this.waitPage(
            '!document.getElementById("session-view").classList.contains("hidden")',
            'suggestion-capture-visible'
        );
        await this.waitPage(
            `Number(document.querySelector('input[name="weight-0-0"]')?.dataset.suggestion)===${expected.weight}&&Number(document.querySelector('input[name="reps-0-0"]')?.dataset.suggestion)===${expected.reps}`,
            'public-suggestion-matches-last-capture'
        );
        await this.press('.last-workout-info button');
        assert.equal(
            Number(await this.client.evaluate('document.querySelector(\'input[name="weight-0-0"]\').value')),
            expected.weight
        );
        this.pendingDelete = 'expected-capture-cancel';
        try {
            await this.press('#cancel-session-btn');
        } finally {
            this.pendingDelete = null;
        }
        await this.waitPage(
            '!document.getElementById("dashboard-view").classList.contains("hidden")',
            'suggestion-cancelled'
        );
        return { weight: expected.weight, reps: expected.reps, publicFillAndCancel: true };
    }
    async progress(plan, docs) {
        const body = docs.filter(raw => exercise(raw)?.name?.stringValue === plan.bodyName);
        assert.equal(body.length, 3, 'EDITOR_QA_PROGRESS_NEEDS_THREE');
        const best = Math.max(...body.map(raw => number(set(raw).pesoTotal)));
        await this.press('#nav-progress');
        await this.waitPage(
            `!![...document.querySelector('#exercise-select').options].find(e=>e.textContent.includes(${javascriptLiteral(plan.bodyName)})&&e.textContent.includes('(3 '))`,
            'legacy-progress-selector'
        );
        const value = await this.client.evaluate(
            `[...document.querySelector('#exercise-select').options].find(e=>e.textContent.includes(${javascriptLiteral(plan.bodyName)})).value`
        );
        await this.field('#exercise-select', value);
        await this.field('#period-select', 'all');
        await this.field('#metric-select', 'weight');
        await this.waitPage(
            `document.getElementById('session-count').textContent==='3'&&Number.parseFloat(document.getElementById('best-record').textContent.replace(',','.'))===${best}&&document.getElementById('best-record').textContent.includes('kg')&&document.querySelectorAll('#progress-data-table tbody tr').length===1&&Number(document.querySelector('#progress-data-table tbody tr')?.lastElementChild.textContent)===${best}&&JSON.stringify(globalThis.Chart?.getChart('progress-chart')?.data.datasets[0].data)===${javascriptLiteral(JSON.stringify([best]))}`,
            'real-progress-chart-table-stats'
        );
        const bestReps = Math.max(...body.map(raw => number(set(raw).reps)));
        await this.field('#metric-select', 'reps');
        await this.waitPage(
            `document.getElementById('session-count').textContent==='3'&&Number.parseFloat(document.getElementById('best-record').textContent)===${bestReps}&&document.querySelectorAll('#progress-data-table tbody tr').length===1&&Number(document.querySelector('#progress-data-table tbody tr')?.lastElementChild.textContent)===${bestReps}&&JSON.stringify(globalThis.Chart?.getChart('progress-chart')?.data.datasets[0].data)===${javascriptLiteral(JSON.stringify([bestReps]))}`,
            'real-progress-reps-chart-table-stats'
        );
        const volumes = body.map(raw => number(set(raw).pesoTotal) * number(set(raw).reps)),
            bestVolume = Math.max(...volumes),
            dayVolume = volumes.reduce((sum, volume) => sum + volume, 0);
        await this.field('#metric-select', 'volume');
        await this.waitPage(
            `document.getElementById('session-count').textContent==='3'&&Number.parseFloat(document.getElementById('best-record').textContent)===${bestVolume}&&document.querySelectorAll('#progress-data-table tbody tr').length===1&&Number(document.querySelector('#progress-data-table tbody tr')?.lastElementChild.textContent)===${dayVolume}&&JSON.stringify(globalThis.Chart?.getChart('progress-chart')?.data.datasets[0].data)===${javascriptLiteral(JSON.stringify([dayVolume]))}`,
            'real-progress-volume-chart-table-stats'
        );
        return { sessions: 3, best, bestReps, bestVolume, dayVolume, chartTableAndStatsAgree: true };
    }
}
