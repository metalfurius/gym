#!/usr/bin/env node
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { canonicalCandidate, startCandidateServer } from './live-sync-qa-browser.mjs';
import { parseOptions, parseCredentials, redactor, until, assertFrozenPreserved } from './live-sync-qa-protocol.mjs';
import { createQaArtifacts } from './live-sync-qa-artifacts.mjs';
import { EditorBrowser } from './live-editor-qa-browser.mjs';
import {
    EditorApi,
    EditorCoordination,
    fixturePlan,
    ownsFixture,
    counterValue,
    verifyRawEdit,
    verifyEditReceipt,
    verifySeedAuthority,
    verifyRoutineSeed,
    verifyCreateReceipt,
    telemetryDelta,
    coordinationPhase,
    hash,
    safeRaw,
    rawId,
    rawData,
    number,
    exercise,
    set,
    PRIMARY_UID,
    PROJECT,
} from './live-editor-qa-protocol.mjs';
import { liveEditorPhases, editorChanges } from './live-editor-qa-scenarios.mjs';

const CHECKOUT = fileURLToPath(new URL('../', import.meta.url));
const counterPath = 'app_data/session_revision';
const entryMeta = entry => ({
    id: entry.id,
    sessionId: entry.descriptor.payload.sessionId,
    operationId: entry.descriptor.payload.operationId,
    intentHash: hash(entry.descriptor.payload),
    predecessorOperationId: entry.descriptor.payload.predecessorOperationId,
    baseUpdateTime: entry.descriptor.payload.baseline.updateTime,
});
const docMeta = document => ({ id: rawId(document), hash: hash(document) });

export async function runEditorQa(options, credentials, candidate) {
    const artifacts = createQaArtifacts({ output: options.output, checkoutRoot: CHECKOUT });
    let result, failure;
    try {
        result = await run(options, credentials, candidate, artifacts);
    } catch (error) {
        failure = error;
    }
    try {
        artifacts.close();
    } catch (error) {
        if (failure) failure.message += '; QA_ARTIFACT_CLOSE_FAILED';
        else failure = error;
    }
    if (failure) throw failure;
    console.log(
        JSON.stringify({
            status: result.status,
            sourceSha: options.sha,
            runId: options.runId,
            role: options.role,
            output: artifacts.output,
        })
    );
    return result;
}

async function run(options, credentials, candidate, artifacts) {
    const signal = AbortSignal.timeout(900_000),
        plan = fixturePlan(options.runId, options),
        phases = liveEditorPhases();
    const clean = redactor([
        credentials.primary.email,
        credentials.primary.password,
        credentials.other?.email,
        credentials.other?.password,
        candidate.apiKey,
    ]);
    const api = new EditorApi({
        apiKey: candidate.apiKey,
        account: credentials.primary,
        clean,
        signal,
        runId: options.runId,
        plan,
    });
    const other =
        credentials.other && options.role === 'A'
            ? new EditorApi({
                apiKey: candidate.apiKey,
                account: credentials.other,
                clean,
                signal,
                runId: options.runId,
                plan,
            })
            : null;
    const trace = [],
        rawSnapshots = [],
        images = [],
        results = [],
        cleanupErrors = [],
        local = { known: new Map(), createdRoutines: new Map() };
    let coord,
        browser,
        server,
        baseline = [],
        otherBaseline,
        previousPreferences,
        currentPhase = 'startup',
        primaryError;
    let seeded = false,
        browserStarted = false,
        browserLoggedIn = false;
    const record = {
        scope: 'real SDK/Firebase paired editor QA when explicitly enabled',
        live: true,
        sourceSha: options.sha,
        revision: candidate.release.revision,
        role: options.role,
        runId: options.runId,
        project: PROJECT,
        platform: process.platform,
        nodeVersion: process.version,
        timezone: 'Europe/Paris',
        sourceAssetCount: Object.keys(candidate.release.assets || {}).length,
        baseCalendarIso: options.baseCalendarIso,
        currentCalendarIso: options.currentCalendarIso,
        physicalPhone: false,
        installedPwa: false,
        startedAt: new Date().toISOString(),
        phases: results,
        requiredPhases: phases.length,
        notes: [
            'Unmodified Git asset graph; no SDK/import-map/HTML/request replacement.',
            'Create-only marked legacy fixtures use canonical atomic create receipts; edits and session deletion use public UI.',
            'Raw comparisons use actual server-returned Values, including documented timestamp normalization.',
            'Application telemetry and QA verification reads are recorded separately; neither is a billing claim.',
        ],
    };
    const preferences = async () => rawData(await api.owned('app_data/user_preferences', true)) || {};
    const counter = () => api.owned(counterPath);
    const keepRaw = (label, value) => {
        rawSnapshots.push({ phase: currentPhase, label, value });
        return value;
    };
    const read = async id => {
        const value = await api.session(id, true);
        assert(!value || ownsFixture(value, plan), 'EDITOR_QA_UNMARKED_DOCUMENT_FOR_WRITE');
        return keepRaw('server:' + id, value);
    };
    const image = async label => {
        assert(images.length < 8, 'EDITOR_QA_IMAGE_COUNT_LIMIT');
        images.push(await browser.captureDialog(label));
    };
    const control = async () => coord.verify(await api.get(coord.resource));
    const completed = async name => {
        const state = await control();
        return ['A', 'B']
            .map(role => state[`role${role}`]?.completed?.[name]?.action)
            .find(value => value && !value.standby);
    };
    const manifest = async () => (await completed('A-three-public-captures')).captures;
    const currentKnown = async () => {
        const state = await control(),
            known = new Map(local.known);
        for (const item of state.roleA.completed['fixtures-before-browser-auth']?.seeds || []) {
            known.set(item.id, item.hash);
        }
        for (const phase of phases) {
            for (const role of ['A', 'B']) {
                const action = state[`role${role}`]?.completed?.[phase.name]?.action;
                for (const item of action?.serverChanges || []) known.set(item.id, item.hash);
                for (const item of action?.captures || []) known.set(item.id, item.hash);
            }
        }
        return known;
    };
    const verifyBaseline = async () => {
        const all = await api.stableSessions();
        for (const before of baseline) {
            assert.equal(
                hash(all.find(item => item.name === before.name)),
                hash(before),
                'EDITOR_QA_PREEXISTING_DATA_CHANGED'
            );
        }
        const own = all.filter(item => !baseline.some(old => old.name === item.name));
        assert(
            own.every(item => ownsFixture(item, plan)),
            'EDITOR_QA_UNEXPLAINED_NEW_SESSION'
        );
        return { all, own };
    };
    const verifyCounter = async (before, expectedDelta, id) => {
        const value = await counter();
        assert.equal(
            counterValue(value),
            counterValue(before) + BigInt(expectedDelta),
            'EDITOR_QA_COUNTER_NOT_EXACTLY_ONCE'
        );
        if (expectedDelta) assert.equal(value.fields.lastSessionId.stringValue, id);
        return { revision: value.fields.revision.integerValue, hash: hash(value) };
    };
    const checkReceipt = async (entry, status) => {
        const raw = safeRaw(await api.owned(`session_edits/${entry.id}`));
        keepRaw('receipt:' + entry.id, raw);
        return verifyEditReceipt(raw, entry, status);
    };
    const settle = async entries => {
        await browser.stableEmpty();
        for (const entry of entries) {
            await until(
                async () => {
                    const raw = await api.owned(`session_edits/${entry.id}`, true);
                    return raw?.fields.status?.stringValue === 'applied';
                },
                { signal, label: 'real-owned-edit-receipt-applied' }
            );
        }
    };
    const headMatches = async (id, operationId, expectedRevision) => {
        const raw = safeRaw(await api.owned(`session_edit_heads/${id}`));
        keepRaw('head:' + id, raw);
        assert.deepEqual(Object.keys(raw.fields).sort(), ['lastOperationId', 'revision', 'sessionId']);
        assert.equal(raw.fields.sessionId.stringValue, id);
        assert.equal(raw.fields.lastOperationId.stringValue, operationId);
        assert.equal(raw.fields.revision.integerValue, expectedRevision);
        return hash(raw);
    };
    const edit = async (id, changes, bodyweight = true) => {
        const before = await read(id),
            beforeCounter = await counter();
        assert(ownsFixture(before, plan), 'EDITOR_QA_UNOWNED_EDIT');
        if (changes === local.remoteChanges) {
            const held = await completed('B-captures-base-and-local-draft-before-A');
            assert.equal(held.baseHash, hash(before), 'EDITOR_QA_B_DID_NOT_CAPTURE_CURRENT_BASE_FIRST');
        }
        await browser.open(id);
        const copied = await browser.copy();
        assert.equal(hash(copied.value), hash(before), 'EDITOR_QA_EDITOR_BASE_NOT_SERVER_RAW');
        const saved = await browser.submit(changes, 'edit.saved');
        await settle([saved.entry]);
        const after = await read(id),
            proof = verifyRawEdit(before, after, changes, { bodyweight });
        const next = await verifyCounter(beforeCounter, 1, id),
            receipt = await checkReceipt(saved.entry, 'applied');
        assert.equal(receipt.revision, next.revision);
        assert.equal(receipt.afterHash, hash(after.fields), 'EDITOR_QA_RECEIPT_AFTER_FIELDS_MISMATCH');
        const headHash = await headMatches(id, saved.entry.id, next.revision);
        if (images.length < 3) await image('confirmed-' + currentPhase);
        await browser.closeEditor();
        return {
            proof,
            receipt,
            headHash,
            operation: entryMeta(saved.entry),
            counter: next,
            serverChanges: [docMeta(after)],
        };
    };
    const surfaces = async () => {
        await browser.clockAt(options.currentCalendarIso);
        await browser.reload();
        await browser.stableEmpty();
        const { all, own } = await verifyBaseline(),
            known = await currentKnown();
        for (const raw of own) assert.equal(hash(raw), known.get(rawId(raw)), 'EDITOR_QA_UNEXPECTED_FIXTURE_CHANGE');
        assert.equal(own.length, [...known.values()].filter(Boolean).length, 'EDITOR_QA_FIXTURE_MEMBERSHIP_CHANGED');
        const history = await browser.allHistoryIds();
        assert.deepEqual([...history].sort(), all.map(rawId).sort(), 'EDITOR_QA_HISTORY_ID_SET');
        const details = [];
        for (const raw of own) details.push(await browser.inspectDetail(raw));
        await browser.press('#nav-dashboard');
        const dateKey = raw =>
            new Intl.DateTimeFormat('en-CA', {
                timeZone: 'Europe/Paris',
                year: 'numeric',
                month: '2-digit',
                day: '2-digit',
            }).format(new Date(raw.fields.fecha.timestampValue));
        const month = all.filter(raw => dateKey(raw).slice(0, 7) === options.currentMonthKey).length;
        const day = all.filter(raw => dateKey(raw) === options.currentDateKey).length;
        const week = all.filter(
            raw => dateKey(raw) >= options.currentWeek && dateKey(raw) <= options.currentDateKey
        ).length;
        await browser.waitQueue(
            state => state.monthCount === month && Number(state.weekly.split('/')[0]) === week,
            'editor-hub-counts-preserved'
        );
        await browser.waitPage(
            `new RegExp('(^|[^0-9])${day} (sesiones|sessions)([^a-z]|$)').test(document.querySelector('#activity-calendar .is-today')?.title||'')`,
            'editor-calendar-count-preserved'
        );
        const progress = await browser.progress(plan, own);
        const latest = own
            .filter(raw => exercise(raw)?.name?.stringValue === plan.bodyName)
            .sort((a, b) => Date.parse(a.fields.fecha.timestampValue) - Date.parse(b.fields.fecha.timestampValue))
            .at(-1);
        const suggestion = await browser.suggestions(plan, {
            weight: number(set(latest).peso),
            reps: number(set(latest).reps),
        });
        assert.equal(hash(await api.stableSessions()), hash(all), 'EDITOR_QA_SUGGESTION_CREATED_SESSION');
        const reads = await browser.warmBudget();
        return {
            serverCount: all.length,
            fixtureCount: own.length,
            historyIds: history,
            details,
            progress,
            suggestion,
            counts: { month, week, day },
            warmReadBudget: reads,
            queueEmpty: true,
        };
    };
    async function action(spec) {
        if (spec.actor !== 'both' && spec.actor !== options.role) return { standby: true };
        switch (spec.action) {
            case 'initial':
                await browser.clockAt(options.currentCalendarIso);
                await browser.reload();
                await browser.stableEmpty();
                return { owner: (await browser.queueState()).owner, seededIds: plan.seedIds };
            case 'captures': {
                const captures = [];
                for (const item of plan.captures) {
                    const before = await api.stableSessions(),
                        beforeCounter = await counter();
                    await browser.clockAt(item.calendarIso);
                    await browser.reload();
                    await browser.assertOwner();
                    await browser.selectRoutine(plan.routineId);
                    await browser.press('#start-session-btn');
                    await browser.waitPage(
                        '!document.getElementById("session-view").classList.contains("hidden")',
                        'public-capture-started'
                    );
                    await browser.field('input[name="weight-0-0"]', item.weight);
                    await browser.field('input[name="reps-0-0"]', item.reps);
                    await browser.press('#save-session-btn');
                    const raw = await until(
                        async () => {
                            const after = await api.sessions(),
                                added = after.filter(row => !before.some(old => old.name === row.name));
                            if (!added.length) return false;
                            assert.equal(added.length, 1, 'EDITOR_QA_CAPTURE_DUPLICATED');
                            return added[0];
                        },
                        { signal, label: 'one-public-capture-one-server-id' }
                    );
                    assert(ownsFixture(raw, plan));
                    assert.equal(number(set(raw).peso), item.weight);
                    assert.equal(number(set(raw).reps), 8);
                    assert.equal(Date.parse(raw.fields.fecha.timestampValue), Date.parse(item.calendarIso));
                    const next = await verifyCounter(beforeCounter, 1, rawId(raw));
                    verifyCreateReceipt(
                        safeRaw(await api.owned(`session_mutations/${rawId(raw)}/receipts/create`)),
                        rawId(raw),
                        next.revision
                    );
                    await browser.stableEmpty();
                    await browser.waitPage(
                        '!document.getElementById("dashboard-view").classList.contains("hidden")',
                        'capture-durable-ui-finalized'
                    );
                    keepRaw('public-capture', raw);
                    captures.push(docMeta(raw));
                    local.known.set(rawId(raw), hash(raw));
                }
                await browser.clockAt(options.currentCalendarIso);
                return { captures };
            }
            case 'keyboard': {
                const before = await read(plan.mainId),
                    beforeCounter = await counter(),
                    beforeKnown = (await browser.queueState()).known.length;
                const observed = await browser.keyboardValidation(plan.mainId);
                assert.equal(hash(await read(plan.mainId)), hash(before));
                await verifyCounter(beforeCounter, 0, plan.mainId);
                assert.equal(
                    (await browser.queueState()).known.length,
                    beforeKnown,
                    'EDITOR_QA_INVALID_INPUT_ENQUEUED'
                );
                return observed;
            }
            case 'edit':
                if (spec.change === 'remote') local.remoteChanges = editorChanges('remote', options.runId);
                return edit(
                    plan.mainId,
                    local.remoteChanges && spec.change === 'remote'
                        ? local.remoteChanges
                        : editorChanges(spec.change, options.runId)
                );
            case 'invalid-body':
                return edit(plan.deletedId, editorChanges('invalidBody', options.runId));
            case 'surfaces':
                return surfaces();
            case 'offline-first': {
                local.beforeOffline = await read(plan.mainId);
                local.beforeOfflineCounter = await counter();
                await browser.open(plan.mainId);
                await browser.network(true);
                local.first = (await browser.submit(editorChanges('first', options.runId), 'edit.pending')).entry;
                keepRaw('durable-first-intent', local.first.descriptor.payload);
                await image('offline-first-durable');
                await browser.closeEditor();
                assert.equal(hash(await read(plan.mainId)), hash(local.beforeOffline));
                await verifyCounter(local.beforeOfflineCounter, 0, plan.mainId);
                return { operation: entryMeta(local.first), serverUnchanged: true };
            }
            case 'offline-second': {
                await browser.open(plan.mainId, true);
                local.second = (await browser.submit(editorChanges('second', options.runId), 'edit.pending')).entry;
                assert.equal(
                    local.second.descriptor.payload.predecessorOperationId,
                    local.first.id,
                    'EDITOR_QA_MISSING_EXPLICIT_CHAIN'
                );
                assert.notEqual(local.first.id, local.second.id);
                keepRaw('durable-second-intent', local.second.descriptor.payload);
                await browser.closeEditor();
                await verifyCounter(local.beforeOfflineCounter, 0, plan.mainId);
                assert.equal(
                    hash(await read(plan.mainId)),
                    hash(local.beforeOffline),
                    'EDITOR_QA_OFFLINE_SERVER_CHANGED'
                );
                return { operations: [entryMeta(local.first), entryMeta(local.second)], serverUnchanged: true };
            }
            case 'pending-surface': {
                await browser.open(plan.mainId, true);
                const copied = await browser.copy();
                keepRaw('pending-copy', copied);
                assert.equal(copied.operationId, local.second.id);
                verifyRawEdit(
                    local.beforeOffline,
                    copied.value,
                    [...editorChanges('first', options.runId), ...editorChanges('second', options.runId)],
                    { committed: false }
                );
                await image('offline-two-chained');
                await browser.closeEditor();
                await browser.waitPage(
                    `document.querySelector(${JSON.stringify(`#history-list li[data-session-id="${plan.mainId}"] .session-name`)})?.textContent===${JSON.stringify(editorChanges('first', options.runId)[0].value)}`,
                    'pending-label-in-history'
                );
                return { pendingOperation: local.second.id, copiedDraftHash: hash(copied), pendingLabelVisible: true };
            }
            case 'cold':
                return browser.coldEditProfile([local.first, local.second]);
            case 'reconnect': {
                await browser.network(false);
                await settle([local.first, local.second]);
                const after = await read(plan.mainId),
                    next = await verifyCounter(local.beforeOfflineCounter, 2, plan.mainId);
                const proof = verifyRawEdit(local.beforeOffline, after, [
                    ...editorChanges('first', options.runId),
                    ...editorChanges('second', options.runId),
                ]);
                const receipts = [
                    await checkReceipt(local.first, 'applied'),
                    await checkReceipt(local.second, 'applied'),
                ];
                assert.equal(BigInt(receipts[1].revision), BigInt(receipts[0].revision) + 1n);
                assert.equal(receipts[0].afterHash, hash(local.second.descriptor.payload.baseline.fields));
                assert.equal(receipts[1].afterHash, hash(after.fields));
                await headMatches(plan.mainId, local.second.id, next.revision);
                return {
                    operations: [entryMeta(local.first), entryMeta(local.second)],
                    receipts,
                    proof,
                    counter: next,
                    serverChanges: [docMeta(after)],
                };
            }
            case 'no-reapply': {
                const proof = await completed('A-reconnect-chain-exactly-once'),
                    before = await counter();
                const raw = await read(plan.mainId);
                await browser.reload();
                await browser.stableEmpty();
                await browser.network(true);
                await browser.network(false);
                await browser.reload();
                await browser.stableEmpty();
                await verifyCounter(before, 0, plan.mainId);
                assert.equal(hash(await read(plan.mainId)), hash(raw));
                for (const item of proof.receipts) {
                    assert.equal(
                        hash(safeRaw(await api.owned(`session_edits/${item.operationId}`))),
                        item.hash,
                        'EDITOR_QA_REPLAY_RECEIPT_CHANGED'
                    );
                }
                return { exactSameReceiptsAndCounter: true, noForcedLostAckClaim: true };
            }
            case 'stale-base': {
                local.staleBefore = await read(plan.mainId);
                await browser.open(plan.mainId);
                assert.equal(hash((await browser.copy()).value), hash(local.staleBefore));
                for (const value of editorChanges('stale', options.runId)) await browser.type(value);
                const copy = await browser.copy();
                keepRaw('B-held-stale-draft-before-A', copy);
                return {
                    baseHash: hash(local.staleBefore),
                    baseUpdateTime: local.staleBefore.updateTime,
                    draftHash: hash(copy),
                };
            }
            case 'stale-submit': {
                const current = await read(plan.mainId),
                    beforeCounter = await counter();
                assert.notEqual(current.updateTime, local.staleBefore.updateTime);
                assert.equal(
                    hash((await browser.copy()).value.document),
                    hash(local.staleBefore),
                    'EDITOR_QA_B_BASE_NOT_HELD'
                );
                local.conflict = (await browser.submit([], 'edit.conflict')).entry;
                const receipt = await checkReceipt(local.conflict, 'conflict');
                local.oldConflictReceipt = receipt;
                await verifyCounter(beforeCounter, 0, plan.mainId);
                assert.equal(hash(await read(plan.mainId)), hash(current));
                const copy = await browser.copy();
                assert.equal(copy.operationId, local.conflict.id);
                verifyRawEdit(local.staleBefore, copy.value, editorChanges('stale', options.runId), {
                    committed: false,
                });
                keepRaw('B-conflicted-retained-copy', copy);
                await image('stale-conflict');
                return {
                    operation: entryMeta(local.conflict),
                    receipt,
                    retainedDraftHash: hash(copy),
                    currentVersion: current.updateTime,
                };
            }
            case 'review': {
                local.reviewBefore = await read(plan.mainId);
                await browser.press('[data-edit-review]');
                await browser.status('edit.reviewed');
                const rows = await browser.client.evaluate(
                    '[...document.querySelectorAll("[data-edit-comparison] tr")].map(e=>e.textContent)'
                );
                assert(
                    rows.some(
                        row =>
                            row.includes(`Remote A ${options.runId}`) &&
                            row.includes(`Local B retained ${options.runId}`)
                    ),
                    'EDITOR_QA_NO_CURRENT_LOCAL_COMPARISON'
                );
                const copy = await browser.copy();
                assert.equal(hash(copy.value.document), hash(local.reviewBefore));
                assert.equal(copy.operationId, local.conflict.id);
                assert.equal(
                    hash(copy.value.changes),
                    hash(editorChanges('stale', options.runId)),
                    'EDITOR_QA_REVIEW_LOST_LOCAL_CHANGES'
                );
                keepRaw('explicit-review-current-and-local', copy);
                return { currentVersion: local.reviewBefore.updateTime, rows, copyHash: hash(copy) };
            }
            case 'resolve': {
                const beforeCounter = await counter();
                const saved = await browser.submit([], 'edit.saved');
                assert.notEqual(saved.entry.id, local.conflict.id);
                await settle([saved.entry]);
                const after = await read(plan.mainId);
                const proof = verifyRawEdit(local.reviewBefore, after, editorChanges('stale', options.runId));
                const receipt = await checkReceipt(saved.entry, 'applied'),
                    next = await verifyCounter(beforeCounter, 1, plan.mainId);
                assert.equal(receipt.afterHash, hash(after.fields));
                assert.equal(
                    hash(safeRaw(await api.owned(`session_edits/${local.conflict.id}`))),
                    local.oldConflictReceipt.hash
                );
                await headMatches(plan.mainId, saved.entry.id, next.revision);
                await browser.closeEditor();
                return {
                    proof,
                    receipt,
                    operation: entryMeta(saved.entry),
                    counter: next,
                    oldReceiptUnchanged: true,
                    serverChanges: [docMeta(after)],
                };
            }
            case 'delete-base': {
                local.deleteBefore = await read(plan.deletedId);
                await browser.open(plan.deletedId);
                assert.equal(hash((await browser.copy()).value), hash(local.deleteBefore));
                for (const value of editorChanges('deleted', options.runId)) await browser.type(value);
                return { baseHash: hash(local.deleteBefore), sessionId: plan.deletedId };
            }
            case 'delete-remote': {
                const held = await completed('B-holds-delete-target-draft'),
                    current = await read(plan.deletedId),
                    before = await counter();
                assert.equal(hash(current), held.baseHash);
                assert(ownsFixture(current, plan));
                await browser.deleteOwned(plan.deletedId);
                await until(async () => !(await api.session(plan.deletedId, true)), {
                    signal,
                    label: 'public-remote-delete-confirmed',
                });
                const next = await verifyCounter(before, 1, plan.deletedId),
                    receipt = await api.owned(`session_mutations/${plan.deletedId}/receipts/delete`);
                assert.equal(receipt.fields.changed.booleanValue, true);
                assert.equal(receipt.fields.revision.integerValue, next.revision);
                return {
                    deletedId: plan.deletedId,
                    counter: next,
                    serverChanges: [{ id: plan.deletedId, hash: null }],
                };
            }
            case 'deleted-draft': {
                const before = await counter();
                local.deleted = (await browser.submit([], 'edit.conflict')).entry;
                const receipt = await checkReceipt(local.deleted, 'deleted');
                await verifyCounter(before, 0, plan.deletedId);
                await browser.closeEditor();
                await browser.open(plan.deletedId, true);
                await browser.press('[data-edit-review]');
                await browser.status('edit.deleted');
                assert((await browser.state()).saveDisabled);
                const copy = await browser.copy();
                keepRaw('deleted-inspection-copy', copy);
                assert.equal(copy.value.document.name, local.deleteBefore.name);
                assert.equal(copy.operationId, local.deleted.id);
                assert.equal(copy.value.sourceOperationId, local.deleted.id);
                assert.equal(
                    hash(copy.value.changes),
                    hash(editorChanges('deleted', options.runId)),
                    'EDITOR_QA_DELETED_COPY_LOST_LOCAL_CHANGES'
                );
                verifyRawEdit(local.deleteBefore, copy.value.document, editorChanges('deleted', options.runId), {
                    committed: false,
                });
                assert(!(await api.session(plan.deletedId, true)), 'EDITOR_QA_DELETED_SESSION_RECREATED');
                await image('remote-deleted-copy');
                await browser.closeEditor();
                return {
                    operation: entryMeta(local.deleted),
                    receipt,
                    copyHash: hash(copy),
                    saveDisabled: true,
                    recreated: false,
                };
            }
            case 'discard-deleted':
                await browser.open(plan.deletedId, true);
                await browser.press('[data-edit-discard-pending]');
                await browser.status('edit.discarded');
                await browser.closeEditor();
                await browser.stableEmpty();
                assert(!(await api.session(plan.deletedId, true)));
                return { discardedAfterReceiptFence: true };
            case 'owner-queue': {
                local.ownerTarget = (await manifest()).at(-1).id;
                local.ownerBefore = await read(local.ownerTarget);
                local.ownerCounter = await counter();
                await browser.open(local.ownerTarget);
                await browser.network(true);
                local.owned = (await browser.submit(editorChanges('owned', options.runId), 'edit.pending')).entry;
                await browser.closeEditor();
                await verifyCounter(local.ownerCounter, 0, local.ownerTarget);
                return { operation: entryMeta(local.owned) };
            }
            case 'owner-other': {
                assert(other);
                await browser.logout();
                await browser.network(false);
                await browser.login(credentials.other);
                const state = await browser.queueState();
                assert.equal(state.owner, 'other');
                assert.equal(state.visiblePending, 0);
                assert(!(await browser.client.evaluate('document.getElementById("saved-workout-editor").open')));
                assert(
                    await browser.client.evaluate('document.getElementById("saved-workout-pending").hidden'),
                    'EDITOR_QA_PRIMARY_DRAFT_VISIBLE_TO_OTHER'
                );
                assert.equal(hash(await other.stableSessions()), otherBaseline);
                assert(!(await api.owned(`session_edits/${local.owned.id}`, true)));
                await verifyCounter(local.ownerCounter, 0, local.ownerTarget);
                return {
                    owner: 'other',
                    primaryIntentHidden: true,
                    otherSessionHashUnchanged: true,
                    primaryReceiptAbsent: true,
                };
            }
            case 'owner-return': {
                await browser.logout();
                await browser.login(credentials.primary);
                await settle([local.owned]);
                const after = await read(local.ownerTarget),
                    proof = verifyRawEdit(local.ownerBefore, after, editorChanges('owned', options.runId), {
                        bodyweight: false,
                    });
                const next = await verifyCounter(local.ownerCounter, 1, local.ownerTarget),
                    receipt = await checkReceipt(local.owned, 'applied');
                return {
                    proof,
                    receipt,
                    counter: next,
                    operation: entryMeta(local.owned),
                    serverChanges: [docMeta(after)],
                };
            }
            default:
                throw new Error('EDITOR_QA_UNKNOWN_FIXED_ACTION');
        }
    }
    try {
        artifacts.verify();
        await api.authenticate();
        const global = rawData(await api.get('runtime_config/sync_protocol')),
            owned = rawData(await api.owned('app_data/sync_protocol'));
        assert.deepEqual(owned, global);
        assert.equal(global.version, 1);
        assert.equal(global.epoch, 'gym-sync-v1-2026-11');
        const editPolicy = rawData(await api.get('runtime_config/saved_edit_protocol'));
        assert.deepEqual(editPolicy, { version: 1, epoch: 'gym-saved-edit-v1' });
        counterValue(await counter());
        baseline = await api.stableSessions();
        assert(baseline.length <= 200, 'EDITOR_QA_BASELINE_EXCEEDS_READ_FIXTURE');
        assert(
            baseline.every(
                raw => Date.parse(raw.fields.fecha?.timestampValue) <= Date.parse(options.currentCalendarIso)
            ),
            'EDITOR_QA_UNPROVABLE_BASELINE_DATE'
        );
        assert(!baseline.some(raw => ownsFixture(raw, plan)), 'EDITOR_QA_UUID_ALREADY_USED');
        previousPreferences = await preferences();
        assert(
            !previousPreferences.weeklyOutcomesByWeek?.[options.currentWeek],
            'EDITOR_QA_FIXTURE_WEEK_ALREADY_FROZEN'
        );
        record.baseline = {
            count: baseline.length,
            hash: hash(baseline),
            frozenHash: hash(previousPreferences.weeklyOutcomesByWeek || {}),
        };
        if (other) {
            await other.authenticate();
            assert.deepEqual(rawData(await other.owned('app_data/sync_protocol')), global);
            otherBaseline = hash(await other.stableSessions());
            record.otherBaselineHash = otherBaseline;
        }
        coord = new EditorCoordination(api, { ...options, revision: candidate.release.revision, signal });
        await coord.claim();
        currentPhase = 'preflight';
        await coord.publish(currentPhase, 'ready');
        await coord.wait(currentPhase, 'ready');
        await coord.publish(currentPhase, 'done', { baselineHash: hash(baseline) });
        assert.equal((await coord.wait(currentPhase, 'done')).baselineHash, hash(baseline));
        server = await startCandidateServer(candidate);
        browser = new EditorBrowser({
            url: server.url,
            candidate,
            clean,
            signal,
            trace,
            role: options.role,
            baseCalendarIso: options.baseCalendarIso,
        });
        browser.runId = options.runId;
        await browser.initialize();
        currentPhase = 'fixtures-before-browser-auth';
        await coord.publish(currentPhase, 'ready');
        await coord.wait(currentPhase, 'ready');
        const fixtureResult = { seeds: [] };
        if (options.role === 'A') {
            seeded = true;
            for (const [id, data] of [
                [plan.routineId, plan.routine],
                [plan.suggestionRoutineId, plan.suggestionRoutine],
            ]) {
                const created = await api.request('PATCH', `users/${PRIMARY_UID}/routines/${id}`, {
                    data,
                    query: { 'currentDocument.exists': 'false' },
                });
                const proof = verifyRoutineSeed(created, data, `projects/${PROJECT}/databases/(default)/documents/users/${PRIMARY_UID}/routines/${id}`);
                keepRaw('routine-stored-authority', safeRaw(created));
                local.createdRoutines.set(id, { data, updateTime: created.updateTime, rawHash: proof.rawHash });
            }
            for (const raw of plan.seeds) {
                const before = await counter(),
                    stored = await api.seed(raw, before);
                keepRaw('seed-requested', raw);
                keepRaw('seed-stored-authority', stored);
                assert(ownsFixture(stored, plan));
                const authority = verifySeedAuthority(raw, stored),
                    next = await verifyCounter(before, 1, rawId(stored)),
                    receipt = verifyCreateReceipt(
                        safeRaw(await api.owned(`session_mutations/${rawId(stored)}/receipts/create`)),
                        rawId(stored),
                        next.revision
                    );
                fixtureResult.seeds.push({ ...docMeta(stored), authority, receipt });
                local.known.set(rawId(stored), hash(stored));
            }
        }
        // A stable key is used by both cleanup and later authoritative checks.
        await coord.publish('fixtures-before-browser-auth', 'done', fixtureResult);
        await coord.wait('fixtures-before-browser-auth', 'done');
        if (options.role === 'B') {
            fixtureResult.seeds = (await control()).roleA.completed['fixtures-before-browser-auth'].seeds;
        }
        await coord.publish('fixtures-before-browser-auth', 'done', fixtureResult);
        // Alias the fixed initial manifest separately from the business phases.
        coord.completed['fixtures-before-browser-auth'] = fixtureResult;
        await browser.start();
        browserStarted = true;
        record.browserVersion = browser.version;
        record.ownedProfileIdentity = hash(browser.profileRealPath);
        await browser.login(credentials.primary);
        browserLoggedIn = true;
        for (const spec of phases) {
            currentPhase = spec.name;
            await coord.publish(currentPhase, 'ready');
            await coord.wait(currentPhase, 'ready');
            const telemetryBefore = await browser.telemetry();
            const qaBefore = { ...api.metrics },
                observed = await action(spec);
            const prefs = await preferences();
            assertFrozenPreserved(previousPreferences, prefs);
            previousPreferences = prefs;
            const telemetryAfter = await browser.telemetry();
            const appTelemetry =
                telemetryBefore.sessionStartedAt === telemetryAfter.sessionStartedAt
                    ? telemetryDelta(telemetryBefore, telemetryAfter)
                    : {
                        epochChangedByBrowserReload: true,
                        before: telemetryBefore,
                        after: telemetryAfter,
                        measurement:
                            'Epochs differ across an explicit browser reload; no cross-epoch read delta or billing inference.',
                    };
            const result = clean({
                action: observed,
                ui: await browser.snapshot(),
                appTelemetry,
                qaVerificationReads: {
                    requests: api.metrics.requests - qaBefore.requests,
                    documentsObserved: api.metrics.documentsObserved - qaBefore.documentsObserved,
                },
                frozenHash: hash(prefs.weeklyOutcomesByWeek || {}),
            });
            for (const item of [...(observed.serverChanges || []), ...(observed.captures || [])]) {
                local.known.set(item.id, item.hash);
            }
            results.push({ name: currentPhase, at: new Date().toISOString(), ...result });
            await coord.publish(currentPhase, 'done', coordinationPhase(result));
            await coord.wait(currentPhase, 'done');
        }
    } catch (error) {
        primaryError = error;
        if (coord?.claimed) {
            try {
                await coord.publish(currentPhase, 'failed', null, { message: clean(error.message) });
            } catch {
                /* preserve primary */
            }
        }
        if (browserStarted) {
            try { record.failureObservation = await browser.failureObservation(plan); }
            catch { record.failureObservation = { status: 'unavailable' }; }
        }
    }
    const cleanupSignal = AbortSignal.timeout(120_000);
    api.signal = cleanupSignal;
    if (browser) browser.signal = cleanupSignal;
    const cleanup = async (name, fn) => {
        try {
            await fn();
        } catch (error) {
            cleanupErrors.push({ name, error: error.message });
        }
    };
    // Fence local immutable edit intents before allowing A to remove fixtures.
    await cleanup('owned-drafts-fenced-before-cleanup', async () => {
        if (browserStarted) {
            await browser.network(false);
            if ((await browser.queueState()).owner !== 'primary') {
                await browser.logout();
                await browser.login(credentials.primary);
            }
            await browser.closeEditor(true);
            const state = await browser.queueState();
            assert(
                state.pending.every(entry => entry.descriptor.payload.userId === PRIMARY_UID),
                'EDITOR_QA_FOREIGN_PENDING_CLEANUP'
            );
            for (const id of new Set(state.pending.map(entry => entry.descriptor.payload.sessionId))) {
                assert(
                    plan.seedIds.includes(id) || (await manifest()).some(item => item.id === id),
                    'EDITOR_QA_UNMARKED_PENDING_CLEANUP'
                );
                await browser.open(id, true);
                await browser.press('[data-edit-discard-pending]');
                await browser.status('edit.discarded');
                await browser.closeEditor();
            }
            await browser.stableEmpty();
        }
        if (coord?.claimed) {
            coord.signal = cleanupSignal;
            await coord.publish('drafts-fenced-before-cleanup', 'done', { safe: true });
            await coord.wait('drafts-fenced-before-cleanup', 'done');
        }
    });
    await cleanup('UUID-owned-session-public-delete', async () => {
        if (options.role !== 'A' || !seeded) return;
        assert(!cleanupErrors.length, 'EDITOR_QA_PEER_DRAFT_STATE_UNPROVEN');
        if (!browserStarted) {
            await browser.start();
            browserStarted = true;
        }
        if (!browserLoggedIn) {
            await browser.login(credentials.primary);
            browserLoggedIn = true;
        }
        await browser.network(false);
        const all = await api.stableSessions(),
            own = all.filter(raw => !baseline.some(old => old.name === raw.name) && ownsFixture(raw, plan));
        const known = await currentKnown();
        for (const raw of own) {
            assert.equal(hash(raw), known.get(rawId(raw)), 'EDITOR_QA_CHANGED_FIXTURE_RETAINED');
            assert(ownsFixture(await api.session(rawId(raw)), plan));
            await browser.deleteOwned(rawId(raw));
            await until(async () => !(await api.session(rawId(raw), true)), {
                signal: cleanupSignal,
                label: 'owned-editor-fixture-public-deletion',
            });
        }
        const remaining = await api.stableSessions();
        assert.deepEqual(remaining, baseline, 'EDITOR_QA_BASELINE_NOT_RESTORED');
    });
    await cleanup('UUID-routines-CAS-only', async () => {
        if (options.role !== 'A' || !seeded) return;
        assert(!(await api.sessions()).some(raw => ownsFixture(raw, plan)), 'EDITOR_QA_ROUTINE_STILL_REFERENCED');
        for (const [id, { data: expected, updateTime, rawHash }] of local.createdRoutines) {
            const resource = `users/${PRIMARY_UID}/routines/${id}`,
                raw = await api.get(resource, true);
            if (!raw) continue;
            verifyRoutineSeed(raw, expected, `projects/${PROJECT}/databases/(default)/documents/users/${PRIMARY_UID}/routines/${id}`);
            assert.equal(hash(safeRaw(raw)), rawHash, 'EDITOR_QA_CHANGED_ROUTINE_RETAINED');
            assert.equal(raw.updateTime, updateTime, 'EDITOR_QA_ROUTINE_VERSION_CHANGED_RETAINED');
            await api.request('DELETE', resource, { query: { 'currentDocument.updateTime': raw.updateTime } });
        }
    });
    if (browser) {
        for (const owner of browser.owners) {
            await cleanup('owned-browser-close', async () => {
                await owner.close();
                browser.closedOwners.add(owner);
            });
        }
        await cleanup('owned-connections-close', () => {
            for (const connection of browser.connections) connection.close();
        });
        if (browser.profile) await cleanup('owned-profile-after-close', () => browser.removeProfile());
    }
    if (server) await cleanup('loopback-server-close', () => server.close());
    await cleanup('source-remained-frozen', () => canonicalCandidate(CHECKOUT, options.sha));
    const identity = () => {
        try {
            artifacts.verify();
        } catch (error) {
            if (
                !cleanupErrors.some(item => item.name === 'private-artifact-identity' && item.error === error.message)
            ) {
                cleanupErrors.push({ name: 'private-artifact-identity', error: error.message });
            }
        }
    };
    identity();
    await cleanup('private-trace-write', () =>
        artifacts.write(
            'trace.json',
            JSON.stringify(
                clean({
                    sourceSha: options.sha,
                    role: options.role,
                    events: trace,
                    rawSnapshots,
                    images,
                    cleanupErrors,
                }),
                null,
                2
            ) + '\n'
        )
    );
    identity();
    const result = {
        ...record,
        status: primaryError || cleanupErrors.length || results.length !== phases.length ? 'failed' : 'passed',
        primaryError: primaryError?.message || null,
        cleanupErrors,
        phaseCount: results.length,
        completedAt: new Date().toISOString(),
        qaVerificationTotals: api.metrics,
    };
    if (coord?.claimed) {
        try {
            coord.signal = AbortSignal.timeout(90_000);
            await coord.publish(
                'final-private-evidence-ready',
                result.status === 'passed' ? 'done' : 'failed',
                { status: result.status },
                result.status === 'failed' ? { message: 'EDITOR_QA_ROLE_FAILED' } : null
            );
            assert.equal((await coord.wait('final-private-evidence-ready', 'done')).status, 'passed');
        } catch (error) {
            result.status = 'failed';
            cleanupErrors.push({ name: 'peer-final-evidence', error: error.message });
        }
    }
    identity();
    if (cleanupErrors.length) result.status = 'failed';
    artifacts.write('result.json', JSON.stringify(clean(result), null, 2) + '\n');
    identity();
    if (cleanupErrors.length) {
        result.status = 'failed';
        artifacts.write('result.json', JSON.stringify(clean(result), null, 2) + '\n');
    }
    return result;
}

export async function main(argv = process.argv.slice(2)) {
    const options = parseOptions(argv);
    if (options['validate-run']) {
        canonicalCandidate(CHECKOUT, options.sha);
        if (process.env.GITHUB_OUTPUT) {
            await fs.appendFile(process.env.GITHUB_OUTPUT, `editor_qa_run_id=${options.runId}\n`);
        }
        console.log(
            JSON.stringify({
                status: 'validated-editor-only-no-services',
                sha: options.sha,
                role: options.role,
                runId: options.runId,
            })
        );
        return;
    }
    const credentials = parseCredentials(process.env.GYM_LIVE_QA_CREDENTIALS_JSON, options.role);
    const result = await runEditorQa(options, credentials, canonicalCandidate(CHECKOUT, options.sha));
    if (result.status !== 'passed') process.exitCode = 1;
}
if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
    main().catch(error => {
        console.error(
            JSON.stringify({ status: 'failed', phase: 'editor-guard-or-artifact', error: redactor()(error.message) })
        );
        process.exitCode = 1;
    });
}
