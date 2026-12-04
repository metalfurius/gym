import { beforeEach, expect, it, jest } from '@jest/globals';
import { __firestoreState, __resetMockFirebase } from '../mocks/firebase-state.js';
import { __resetMockFirestoreBehavior, __setMockTransactionAuthorization, __setMockDocumentResultHandler,
    __setMockTransactionAfterCommit, __getMockTransactionAttempts } from '../mocks/firebase-firestore.js';
import { beginAccountSession } from '../../js/utils/account-scope.js';
import { seedSyncProtocol } from '../utils/sync-protocol-fixture.js';
import { OfflineManager } from '../../js/utils/offline-manager.js';
import { DurableOutbox } from '../../js/utils/durable-outbox.js';
import { LocalFirstCache } from '../../js/utils/local-first-cache.js';
jest.unstable_mockModule('../../js/auth.js', () => ({ getCurrentUser: () => ({ uid: 'A' }) }));
jest.unstable_mockModule('../../js/utils/auth-state.js', () => ({ getCurrentUser: () => ({ uid: 'A' }) }));
const { createWeeklyTargetOperation, persistWeeklyTargetOperation, normalizeWeeklyState, persistWeeklyOutcomes } = await import('../../js/utils/weekly-preferences.js');
const path = 'users/A/app_data/user_preferences', week = '2026-11-23';
const state = () => normalizeWeeklyState(__firestoreState.documents.get(path) || {});
const make = () => {
    const q = new OfflineManager({ outbox: new DurableOutbox(new LocalFirstCache()) }); q.setActiveUser('A');
    q.registerOperationHandler('preferences.saveWeeklyTarget', payload => persistWeeklyTargetOperation({}, payload)); return q;
};
beforeEach(() => { localStorage.clear(); __resetMockFirebase(); __resetMockFirestoreBehavior(); beginAccountSession('A'); seedSyncProtocol('A', { activated: true }); });

it('retains an explicit weekly replacement when a sibling applies its real receipt after denial and loses ACK', async () => {
    const a = make(), b = make(); let stale;
    for (let i = 0; i < 6; i++) {
        await persistWeeklyTargetOperation({}, createWeeklyTargetOperation('A', week, [4, 2, 6, 4, 6, 3][i], state().weeklyTargetsByWeek[week], `2026-11-23T10:0${i}:00.000Z`));
        if (i === 4) stale = createWeeklyTargetOperation('A', week, 5, state().weeklyTargetsByWeek[week], '2026-11-23T10:04:30.000Z');
    }
    a.queueOperation(null, 'observed', { id: 'old-conflict', descriptor: { type: 'preferences.saveWeeklyTarget', payload: stale } });
    await a.persistQueue(); await a.processPendingOperations();
    expect(__firestoreState.documents.get(`${path}/weekly_operations/${stale.operationId}`)).toMatchObject({ status: 'conflict', currentRevision: 6 });
    const payload = createWeeklyTargetOperation('A', week, 5, state().weeklyTargetsByWeek[week], '2026-11-23T11:00:00.123Z');
    const descriptor = { type: 'preferences.saveWeeklyTarget', payload, observedWeeklyConflictIds: a.getObservedWeeklyConflictIds('A', week) };
    let announce, release, denied = false, captured = false;
    const waiting = new Promise(resolve => { announce = resolve; }), gate = new Promise(resolve => { release = resolve; });
    __setMockTransactionAuthorization(() => { denied = true; throw Object.assign(new Error('A denied'), { code: 'permission-denied' }); });
    // Freeze the denial-retry read while its truthful revision-6 snapshot is
    // already captured. B can commit later; A must not cancel the whole intent.
    __setMockDocumentResultHandler(async (snapshot, ref) => {
        if (denied && ref.path === path && !captured) { captured = true; announce(); await gate; }
        return snapshot;
    });
    const first = a.executeWithOfflineHandling(() => persistWeeklyTargetOperation({}, payload), 'save', true, descriptor, { id: 'replacement' })
        .then(value => ({ value }), error => ({ error }));
    await waiting; const original = (await a.outbox.read()).intents.get('replacement');
    __setMockTransactionAuthorization(null); await b.restorePersistedQueue();
    __setMockTransactionAfterCommit(() => { throw Object.assign(new Error('B committed, response lost'), { code: 'unavailable' }); });
    await b.processPendingOperations();
    expect(state().weeklyTargetsByWeek[week]).toMatchObject({ revision: 7, targetSessions: 5 });
    expect(__firestoreState.documents.get(`${path}/weekly_operations/${payload.operationId}`)).toMatchObject({ status: 'applied', revision: 7 });
    release(); const result = await first;
    const cold = make(); await cold.restorePersistedQueue();
    console.log('weekly-cancellation-observation', JSON.stringify({ revision: state().preferencesRevision,
        receipt: __firestoreState.documents.get(`${path}/weekly_operations/${payload.operationId}`),
        acknowledgements: [...cold.acknowledged], pending: cold.getPendingCount(), original }));
    expect(cold.acknowledged.has('replacement')).toBe(false);
    expect(result.error).toMatchObject({ code: 'sync/queued', queueId: 'replacement' });
    expect(cold.getPendingCount()).toBe(2); expect(cold.knownIntents.get('replacement').descriptor).toEqual(original.descriptor);
    expect(cold.knownIntents.get('replacement').timestamp).toBe(original.timestamp);
    __resetMockFirestoreBehavior(); await cold.processPendingOperations();
    expect(cold.acknowledged.get('replacement')).toBe('accepted'); expect(cold.acknowledged.get('old-conflict')).toBe('resolved');
    expect(cold.getPendingCount()).toBe(0); expect(state().preferencesRevision).toBe(7);
    const batch = (await cold.outbox.storage.readRows()).map(row => JSON.parse(row.value.eventsJson)).find(events => events.some(event => event.kind === 'ack' && event.id === 'replacement'));
    expect(batch.map(event => [event.id, event.outcome])).toEqual([['old-conflict', 'resolved'], ['replacement', 'accepted']]);
    const attempts = __getMockTransactionAttempts(); await cold.processPendingOperations(); expect(__getMockTransactionAttempts()).toBe(attempts);
});

it('retains a real derived-weekly-state write after rejection until a bounded recomputation can confirm it', async () => {
    const q = make(), proof = seedSyncProtocol('A', { activated: true });
    const outcomes = { '2026-11-16': { sessionCount: 0, activeDays: 0, targetSessions: 3, met: false } };
    const write = () => persistWeeklyOutcomes({}, 'A', outcomes, {}, { complete: true, nowIso: '2026-11-23T12:00:00.000Z', sessionRevision: 0, protocolProof: proof });
    q.registerOperationHandler('preferences.syncWeeklyState', write);
    __setMockTransactionAuthorization(() => { throw Object.assign(new Error('Denied derived state'), { code: 'permission-denied' }); });
    await expect(q.executeWithOfflineHandling(write, 'sync', true, { type: 'preferences.syncWeeklyState', payload: { userId: 'A' } }, { id: 'derived' }))
        .rejects.toMatchObject({ code: 'sync/queued', queueId: 'derived' });
    const cold = make(); cold.registerOperationHandler('preferences.syncWeeklyState', write); await cold.restorePersistedQueue();
    expect(cold.acknowledged.has('derived')).toBe(false);
    __resetMockFirestoreBehavior(); await cold.processPendingOperations(); expect(cold.acknowledged.get('derived')).toBe('accepted');
    expect(state().weeklyOutcomesByWeek['2026-11-16']).toMatchObject({ met: false, sessionCount: 0 });
});
