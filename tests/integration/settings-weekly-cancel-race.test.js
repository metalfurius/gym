import { afterAll, beforeAll, expect, it } from '@jest/globals';
import { __authState, __firestoreState, __notifyAuthListeners, __resetMockFirebase } from '../mocks/firebase-state.js';
import { __resetMockFirestoreBehavior, __setMockTransactionAuthorization, __setMockDocumentResultHandler, __setMockTransactionAfterCommit } from '../mocks/firebase-firestore.js';
import { mountAppDom, field, until, waitForUi } from '../utils/app-harness.js';
import { seedSyncProtocol } from '../utils/sync-protocol-fixture.js';
import { setCalendarClock } from '../../js/utils/calendar-clock.js';
import { offlineManager, OfflineManager } from '../../js/utils/offline-manager.js';
import { LocalFirstCache } from '../../js/utils/local-first-cache.js';
import { DurableOutbox } from '../../js/utils/durable-outbox.js';
const uid = 'weekly-cancel-owner', week = '2026-11-23', path = `users/${uid}/app_data/user_preferences`;
let weekly;
const state = () => weekly.normalizeWeeklyState(__firestoreState.documents.get(path) || {});
beforeAll(async () => {
    __resetMockFirebase(); __resetMockFirestoreBehavior(); localStorage.clear(); mountAppDom();
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: true });
    setCalendarClock(() => new Date(2026, 10, 28, 12));
    await import('../../js/app.js'); document.dispatchEvent(new Event('DOMContentLoaded')); await waitForUi(20);
    seedSyncProtocol(uid, { activated: true }); __authState.currentUser = { uid, email: `${uid}@example.test` };
    await __notifyAuthListeners(); await waitForUi(30); weekly = await import('../../js/utils/weekly-preferences.js');
});
afterAll(async () => { __resetMockFirestoreBehavior(); setCalendarClock(); __authState.currentUser = null; await __notifyAuthListeners(); });

it('Settings keeps the exact accepted replacement recoverable when another dispatcher commits after its rejection snapshot', async () => {
    let stale;
    for (let i = 0; i < 6; i++) {
        await weekly.persistWeeklyTargetOperation({}, weekly.createWeeklyTargetOperation(uid, week, [4, 2, 6, 4, 6, 3][i], state().weeklyTargetsByWeek[week], `2026-11-23T10:0${i}:00.000Z`));
        if (i === 4) stale = weekly.createWeeklyTargetOperation(uid, week, 5, state().weeklyTargetsByWeek[week], '2026-11-23T10:04:30.000Z');
    }
    await __notifyAuthListeners(); await waitForUi(30); if (offlineManager.processingPromise) await offlineManager.processingPromise;
    offlineManager.queueOperation(null, 'old observed conflict', { id: 'old-conflict', descriptor: { type: 'preferences.saveWeeklyTarget', payload: stale } });
    await offlineManager.persistQueue(); await offlineManager.processPendingOperations();
    expect(state().weeklyTargetsByWeek[week].revision).toBe(6);
    let announce, release, denied = false, captured = false;
    const waiting = new Promise(resolve => { announce = resolve; }), gate = new Promise(resolve => { release = resolve; });
    __setMockTransactionAuthorization(() => { denied = true; throw Object.assign(new Error('Settings A denied'), { code: 'permission-denied' }); });
    __setMockDocumentResultHandler(async (snapshot, ref) => {
        if (denied && ref.path === path && !captured) { captured = true; announce(); await gate; }
        return snapshot;
    });
    field('#weekly-target-days-select', '5'); document.getElementById('weekly-target-save-btn').click(); await waiting;
    const replacement = (await offlineManager.outbox.read()).entries.find(entry => entry.id !== 'old-conflict' && entry.descriptor.type === 'preferences.saveWeeklyTarget');
    expect(replacement.descriptor.payload.baseRevision).toBe(6); expect(replacement.descriptor.observedWeeklyConflictIds).toEqual(['old-conflict']);
    const b = new OfflineManager({ outbox: new DurableOutbox(new LocalFirstCache()) }); b.setActiveUser(uid);
    b.registerOperationHandler('preferences.saveWeeklyTarget', payload => weekly.persistWeeklyTargetOperation({}, payload));
    __setMockTransactionAuthorization(null); await b.restorePersistedQueue();
    __setMockTransactionAfterCommit(() => { throw Object.assign(new Error('B applied, ACK unavailable'), { code: 'unavailable' }); });
    await b.processPendingOperations();
    expect(state().preferencesRevision).toBe(7); expect(state().weeklyTargetsByWeek[week].targetSessions).toBe(5);
    release(); await until(() => !document.getElementById('weekly-target-save-btn').disabled); await waitForUi(20);
    const cold = new OfflineManager({ outbox: new DurableOutbox(new LocalFirstCache()) }); cold.setActiveUser(uid); await cold.restorePersistedQueue();
    console.log('settings-weekly-cancellation-observation', JSON.stringify({ replacement,
        receipt: __firestoreState.documents.get(`${path}/weekly_operations/${replacement.descriptor.payload.operationId}`),
        acknowledgements: [...cold.acknowledged], pending: cold.getPendingCount() }));
    expect(cold.acknowledged.has(replacement.id)).toBe(false); expect(cold.getPendingCount()).toBe(2);
    expect(cold.knownIntents.get(replacement.id).descriptor).toEqual(replacement.descriptor);
    expect(cold.knownIntents.get(replacement.id).timestamp).toBe(replacement.timestamp);
    __resetMockFirestoreBehavior(); await offlineManager.processPendingOperations();
    expect(offlineManager.acknowledged.get(replacement.id)).toBe('accepted'); expect(offlineManager.acknowledged.get('old-conflict')).toBe('resolved');
    expect(offlineManager.getPendingCount()).toBe(0); expect(state().preferencesRevision).toBe(7);
    expect(document.getElementById('weekly-target-days-select').value).toBe('5');
    expect(document.getElementById('weekly-target-conflict-status').classList.contains('hidden')).toBe(true);
});
