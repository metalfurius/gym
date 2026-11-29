import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, jest } from '@jest/globals';
import { __authState, __firestoreState, __notifyAuthListeners, __resetMockFirebase, MockTimestamp } from '../mocks/firebase-state.js';
import { __resetMockFirestoreBehavior, __setMockQueryResultHandler, __setMockWriteFailuresForPath, __setMockTransactionAfterCommit } from '../mocks/firebase-firestore.js';
import { mountAppDom, field, until, waitForUi } from '../utils/app-harness.js';
import { seedSyncProtocol } from '../utils/sync-protocol-fixture.js';
import { setCalendarClock } from '../../js/utils/calendar-clock.js';
import { localFirstCache } from '../../js/utils/local-first-cache.js';
import { offlineManager } from '../../js/utils/offline-manager.js';
import { setLanguage } from '../../js/i18n.js';
import { dailyHubSnapshotKey } from '../../js/utils/daily-hub-snapshot.js';

const uid = 'snapshot-owner';
const preferencesPath = owner => `users/${owner}/app_data/user_preferences`;
const summary = () => document.getElementById('daily-hub-snapshot-status');
const monthCount = () => document.getElementById('daily-hub-month-count').textContent;
const deferred = () => { let resolve; let reject; const promise = new Promise((yes, no) => { resolve = yes; reject = no; }); return { promise, resolve, reject }; };
const online = value => Object.defineProperty(navigator, 'onLine', { configurable: true, value });
const isWeekly = source => source.constraints?.some(item => item.__constraint === 'limit' && item.count === 1501)
    && source.constraints.filter(item => item.__constraint === 'where').length === 1;
let app;
let reads;
let intercept;
let elapsedOffset;
let elapsedSpy;

function seed(owner, count = 1, { old = false } = {}) {
    seedSyncProtocol(owner, { activated: true });
    __firestoreState.documents.set(preferencesPath(owner), { weeklyTargetDays: 3 });
    __firestoreState.documents.set(`users/${owner}/routines/fixture`, { name: `Routine ${owner}`, exercises: [] });
    for (let index = 0; index < count; index++) {
        __firestoreState.documents.set(`users/${owner}/sesiones_entrenamiento/raw-${index}`, {
            id: 'untrusted-data-id', userId: owner, fecha: MockTimestamp.fromDate(new Date(old ? '2024-01-08T10:15:12.123Z' : '2026-11-19T10:00:00.000Z')),
            nombreEntrenamiento: `${owner} ${index}`, ejercicios: [], notas: 'Keep original notes',
        });
    }
}
async function authenticate(owner) {
    __authState.currentUser = owner ? { uid: owner, email: `${owner}@example.test` } : null;
    await __notifyAuthListeners(); await waitForUi(15);
}
const weeklyReads = () => reads.filter(item => item.weekly).length;

describe('actual app Daily Hub snapshot integration', () => {
    beforeAll(async () => {
        __resetMockFirebase(); mountAppDom(); online(true);
        setCalendarClock(() => new Date(2026, 10, 20, 12));
        app = await import('../../js/app.js');
        document.dispatchEvent(new Event('DOMContentLoaded')); await waitForUi(40);
    });
    beforeEach(async () => {
        __resetMockFirestoreBehavior(); online(true); await authenticate(null);
        __firestoreState.documents.clear(); offlineManager.clearPending();
        await offlineManager.persistQueue(); await localFirstCache.clearAll();
        setLanguage('es', { persist: false, apply: true });
        setCalendarClock(() => new Date(2026, 10, 20, 12));
        elapsedOffset = 0; const actualNow = Date.now.bind(Date);
        elapsedSpy = jest.spyOn(Date, 'now').mockImplementation(() => actualNow() + elapsedOffset);
        reads = []; intercept = null;
        __setMockQueryResultHandler((snapshot, source) => {
            if (source.source.path.endsWith('/sesiones_entrenamiento')) reads.push({ weekly: isWeekly(source), source });
            return intercept ? intercept(snapshot, source) : snapshot;
        });
    });
    afterEach(() => { elapsedSpy.mockRestore(); __resetMockFirestoreBehavior(); });
    afterAll(async () => { setCalendarClock(); online(true); await authenticate(null); });

    it.each([0, 2])('does no new Hub session reads across fresh navigation, language, routine and preference edits (%i sessions)', async count => {
        seed(uid, count); await authenticate(uid);
        const initial = reads.length;
        expect(weeklyReads()).toBe(1);
        for (let navigation = 0; navigation < 3; navigation++) {
            document.getElementById('nav-dashboard').click(); await waitForUi(15);
        }
        setLanguage('en', { persist: false, apply: true });
        document.getElementById('day-select').dispatchEvent(new Event('change', { bubbles: true }));
        await waitForUi(30);
        field('#weekly-target-days-select', '4'); document.getElementById('weekly-target-save-btn').click();
        await until(() => __firestoreState.documents.get(preferencesPath(uid)).weeklyTargetDays === 4);
        await until(() => !document.getElementById('weekly-target-save-btn').disabled);
        expect(weeklyReads()).toBe(1);
        expect(reads.slice(initial).filter(item => isWeekly(item.source)
            || item.source.constraints.find(constraint => constraint.__constraint === 'limit')?.count === 1)).toHaveLength(0);
        expect(document.getElementById('daily-hub-weekly-progress').textContent).toBe(`${count}/4`);
        expect(summary().textContent).toContain('Data from');
    });

    it('shares one expired fetch and one optional latest fallback across concurrent presentation requests', async () => {
        seed(uid, 1, { old: true }); await authenticate(uid); reads.length = 0; elapsedOffset += 30_001;
        const gate = deferred(); let held;
        intercept = (snapshot, source) => { if (isWeekly(source)) { held = snapshot; return gate.promise; } return snapshot; };
        const loads = Array.from({ length: 4 }, () => app.refreshDailyHub(__authState.currentUser));
        await until(() => !!held); gate.resolve(held); await Promise.all(loads);
        expect(weeklyReads()).toBe(1);
        expect(reads.filter(item => item.source.constraints.find(constraint => constraint.__constraint === 'limit')?.count === 1)).toHaveLength(1);
        const stored = await localFirstCache.get(dailyHubSnapshotKey(uid));
        expect(stored.sessions).toHaveLength(0);
        expect(stored.latestWorkout).toMatchObject({ id: 'raw-0', fechaIso: '2024-01-08T10:15:12.123Z', notas: 'Keep original notes' });
        expect(document.getElementById('daily-hub-last-workout').textContent).toContain('2024');
    });

    it('lets explicit refresh supersede an older expiry response without replacing the newer UI or durable snapshot', async () => {
        seed(uid); await authenticate(uid); reads.length = 0; elapsedOffset += 30_001;
        const gate = deferred(); let held;
        intercept = (snapshot, source) => { if (isWeekly(source) && !held) { held = snapshot; return gate.promise; } return snapshot; };
        const old = app.refreshDailyHub(__authState.currentUser); await until(() => !!held);
        seed(uid, 2);
        await Promise.all(Array.from({ length: 3 }, () => app.refreshDailyHub(__authState.currentUser, { forceRefresh: true })));
        gate.resolve(held); await old;
        expect(weeklyReads()).toBe(2);
        expect(monthCount()).toBe('2');
        expect((await localFirstCache.get(dailyHubSnapshotKey(uid))).sessions).toHaveLength(2);
    });

    it('retains a dated stale snapshot on refresh failure and permits one explicit retry', async () => {
        seed(uid); await authenticate(uid); const fetchedAt = summary().dataset.fetchedAt;
        reads.length = 0; elapsedOffset += 30_001;
        intercept = (snapshot, source) => isWeekly(source) ? Promise.reject(new Error('Unavailable fixture network')) : snapshot;
        await app.refreshDailyHub(__authState.currentUser);
        expect(monthCount()).toBe('1'); expect(summary().dataset.fetchedAt).toBe(fetchedAt);
        expect(summary().textContent).toContain('No se pudo actualizar');
        expect(document.getElementById('daily-hub-data-status').classList.contains('hidden')).toBe(false);
        intercept = null;
        document.getElementById('daily-hub-refresh-btn').click();
        await until(() => !document.getElementById('daily-hub-refresh-btn').disabled);
        expect(weeklyReads()).toBe(2);
        expect(summary().dataset.cacheState).toBe('fresh');
        expect(summary().dataset.fetchedAt).not.toBe(fetchedAt);
    });

    it.each(['success', 'error'])('keeps a pending A refresh %s from applying status, errors or busy state after A→B→A', async outcome => {
        seed('A', 1); seed('B', 2); await authenticate('A');
        const gate = deferred(); let held;
        intercept = (snapshot, source) => {
            if (isWeekly(source) && source.source.path.includes('/A/') && !held) { held = snapshot; return gate.promise; }
            return snapshot;
        };
        document.getElementById('daily-hub-refresh-btn').click(); await until(() => !!held);
        expect(document.getElementById('daily-hub-refresh-btn').disabled).toBe(true);
        await authenticate('B'); expect(monthCount()).toBe('2');
        expect(document.getElementById('daily-hub-refresh-btn').disabled).toBe(false);
        seed('A', 3); await authenticate('A'); const status = summary().textContent;
        if (outcome === 'success') gate.resolve(held); else gate.reject(new Error('Old A error must stay out of new A UI'));
        await waitForUi(40);
        expect(monthCount()).toBe('3'); expect(summary().textContent).toBe(status);
        expect(document.getElementById('daily-hub-refresh-btn').disabled).toBe(false);
        expect((await localFirstCache.get(dailyHubSnapshotKey('A'))).sessions).toHaveLength(3);
    });

    it('restores the explicit refresh control and reports a rejected derived write without an unhandled UI promise', async () => {
        seed(uid); await authenticate(uid);
        setCalendarClock(() => new Date(2026, 10, 23, 12));
        __setMockWriteFailuresForPath(preferencesPath(uid), 1, new Error('Missing or insufficient permissions'));
        document.getElementById('daily-hub-refresh-btn').click();
        await until(() => !document.getElementById('daily-hub-refresh-btn').disabled);
        expect(document.body.textContent).toContain('No se pudo actualizar el resumen. Vuelve a intentarlo.');
        document.getElementById('daily-hub-refresh-btn').click();
        await until(() => !document.getElementById('daily-hub-refresh-btn').disabled);
        expect(__firestoreState.documents.get(preferencesPath(uid)).weeklyOutcomesByWeek['2026-11-16']).toMatchObject({ sessionCount: 1 });
    });

    it('cold-hydrates a stale offline snapshot with no session requests, then observes remote changes on reconnect', async () => {
        seed(uid, 2); await authenticate(uid); const fetchedAt = summary().dataset.fetchedAt;
        const preferencesBeforeOffline = JSON.stringify(__firestoreState.documents.get(preferencesPath(uid)));
        await authenticate(null); online(false); localFirstCache.memoryCache.clear(); elapsedOffset += 60_000; reads.length = 0;
        await authenticate(uid);
        expect(monthCount()).toBe('2'); expect(reads).toHaveLength(0);
        expect(summary().dataset.fetchedAt).toBe(fetchedAt); expect(summary().textContent).toContain('Sin conexión');
        expect(JSON.stringify(__firestoreState.documents.get(preferencesPath(uid)))).toBe(preferencesBeforeOffline);
        seed(uid, 3); online(true); reads.length = 0;
        window.dispatchEvent(new Event('online'));
        await until(() => monthCount() === '3');
        expect(weeklyReads()).toBe(1);
        expect(summary().dataset.fetchedAt).not.toBe(fetchedAt);
    });

    it.each([1500, 1501])('preserves a bounded %i-result snapshot through offline reinitialization without cached finalization', async count => {
        seed(uid, count); await authenticate(uid);
        const stored = await localFirstCache.get(dailyHubSnapshotKey(uid));
        expect(stored.sessions).toHaveLength(1500); expect(stored.truncated).toBe(count === 1501);
        const initialPreferences = JSON.stringify(__firestoreState.documents.get(preferencesPath(uid)));
        await authenticate(null); online(false); reads.length = 0; localFirstCache.memoryCache.clear();
        await authenticate(uid);
        expect(monthCount()).toBe('1500'); expect(reads).toHaveLength(0);
        expect(document.getElementById('daily-hub-data-status').classList.contains('hidden')).toBe(false);
        expect(JSON.stringify(__firestoreState.documents.get(preferencesPath(uid)))).toBe(initialPreferences);
        expect((await localFirstCache.get(dailyHubSnapshotKey(uid))).truncated).toBe(stored.truncated);
    });

    it('refreshes once after accepted Quick Log and delete, and evicts the saved generation durably', async () => {
        seed(uid); await authenticate(uid); reads.length = 0;
        const previousGeneration = (await localFirstCache.get(dailyHubSnapshotKey(uid))).generationToken;
        const { saveQuickLogEntry } = await import('../../js/modules/session-manager.js');
        const result = await saveQuickLogEntry({ workoutLabel: 'New fixture', dateTimeLocal: '2026-11-20T12:00', notes: 'Original timestamp' });
        expect(result.ok).toBe(true); expect(weeklyReads()).toBe(1); expect(monthCount()).toBe('2');
        const snapshot = await localFirstCache.get(dailyHubSnapshotKey(uid));
        expect(snapshot.generationToken).not.toBe(previousGeneration); expect(snapshot.sessions).toHaveLength(2);
        reads.length = 0; document.getElementById('nav-history').click();
        await until(() => !!document.querySelector(`#history-list button[data-action="delete-session"][data-session-id="${result.data.sessionId}"]`));
        document.querySelector(`#history-list button[data-action="delete-session"][data-session-id="${result.data.sessionId}"]`).click();
        await until(() => monthCount() === '1');
        expect(weeklyReads()).toBe(1);
        expect((await localFirstCache.get(dailyHubSnapshotKey(uid))).sessions).toHaveLength(1);
    });

    it('updates queue presentation without querying expired session data before the shared mutation publisher', async () => {
        seed(uid); await authenticate(uid); reads.length = 0; elapsedOffset += 30_001;
        const queueId = offlineManager.queueOperation(null, 'Presentation fixture', {
            descriptor: { type: 'routines.fetch', payload: { userId: uid } },
        });
        await offlineManager.persistQueue(); await offlineManager.notifyQueueChange();
        expect(document.getElementById('daily-hub-sync-status').textContent).toContain('1');
        await offlineManager.cancelOperation(queueId);
        expect(document.getElementById('daily-hub-sync-status').textContent).not.toContain('1');
        expect(weeklyReads()).toBe(0); expect(monthCount()).toBe('1');
    });

    it('cannot persist or freeze a server result after an older unknown session RPC and a different accepted Quick Log', async () => {
        seed(uid, 0); await authenticate(uid);
        const { db } = await import('../../js/firebase-config.js');
        const { writeSessionDocument } = await import('../../js/utils/session-store.js');
        const { saveQuickLogEntry } = await import('../../js/modules/session-manager.js');
        const unknownPath = `users/${uid}/sesiones_entrenamiento/late-S1`;
        __setMockTransactionAfterCommit(({ writes }) => {
            if (!writes.some(write => write.reference.path === unknownPath)) return;
            __setMockTransactionAfterCommit(null);
            throw new Error('S1 acknowledgement unknown');
        });
        await expect(writeSessionDocument(db, uid, 'late-S1', { userId: uid, nombreEntrenamiento: 'Late S1',
            fecha: MockTimestamp.fromDate(new Date('2026-11-12T10:00:00.000Z')), ejercicios: [] }))
            .rejects.toThrow('S1 acknowledgement unknown');
        expect(__firestoreState.documents.has(unknownPath)).toBe(true);
        const before = JSON.stringify(__firestoreState.documents.get(preferencesPath(uid)));
        const accepted = await saveQuickLogEntry({ workoutLabel: 'Independent S2', dateTimeLocal: '2026-11-13T12:00', notes: 'Independent receipt' });
        expect(accepted.ok).toBe(true); expect(monthCount()).toBe('2');
        await app.refreshDailyHub(__authState.currentUser, { forceRefresh: true });
        expect(JSON.stringify(__firestoreState.documents.get(preferencesPath(uid)))).toBe(before);
        await expect(localFirstCache.getEntry(dailyHubSnapshotKey(uid), { requireVerified: true }))
            .rejects.toMatchObject({ code: 'cache/persistence-unavailable' });
        const pending = (await localFirstCache.invalidationRows()).filter(row => row.value.pending);
        expect(pending.length).toBeGreaterThan(0);
        expect(pending.every(row => row.value.mutation.sessionId === 'late-S1')).toBe(true);
        expect(summary().textContent).toContain('no se pudieron conservar');
    });
});
