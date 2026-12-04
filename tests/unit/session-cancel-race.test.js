import { beforeEach, expect, it, jest } from '@jest/globals';
import { __resetMockFirebase, __firestoreState } from '../mocks/firebase-state.js';
import { __resetMockFirestoreBehavior, __setMockTransactionAuthorization, __setMockTransactionAfterCommit, __getMockTransactionAttempts } from '../mocks/firebase-firestore.js';
import { beginAccountSession } from '../../js/utils/account-scope.js';
import { seedSyncProtocol } from '../utils/sync-protocol-fixture.js';
import { OfflineManager } from '../../js/utils/offline-manager.js';
import { DurableOutbox } from '../../js/utils/durable-outbox.js';
import { expectSessionCacheFences } from '../utils/session-cache-fences.js';
import { LocalFirstCache, localFirstCache } from '../../js/utils/local-first-cache.js';
let user = { uid: 'A' };
jest.unstable_mockModule('../../js/auth.js', () => ({ getCurrentUser: () => user }));
jest.unstable_mockModule('../../js/utils/auth-state.js', () => ({ getCurrentUser: () => user }));
const { writeSessionDocument } = await import('../../js/utils/session-store.js');
const make = (type, handler) => {
    const q = new OfflineManager({ outbox: new DurableOutbox(new LocalFirstCache()) }); q.setActiveUser('A');
    q.registerOperationHandler(type, (_payload, invocation) => handler(invocation)); return q;
};
beforeEach(() => {
    localStorage.clear(); localFirstCache.memoryCache.clear(); __resetMockFirebase(); __resetMockFirestoreBehavior();
    user = { uid: 'A' }; beginAccountSession('A'); seedSyncProtocol('A', { activated: true });
});

it.each(['session.save', 'quicklog.save', 'session.delete'].flatMap(type => ['direct', 'replay'].map(dispatch => [type, dispatch])))('retains %s after %s rejection when a sibling commits the SAME durable queue ID before error handling', async (type, dispatch) => {
    const remove = type === 'session.delete';
    if (remove) await writeSessionDocument({}, 'A', 'same-session', { userId: 'A', label: 'original' });
    const revision = () => __firestoreState.documents.get('users/A/app_data/session_revision').revision;
    const write = invocation => writeSessionDocument({}, 'A', 'same-session', remove ? null : { userId: 'A', label: 'original' }, { remove, invocation });
    let announce, release;
    const waiting = new Promise(resolve => { announce = resolve; }), gate = new Promise(resolve => { release = resolve; });
    const rejectedWrite = async invocation => { try { return await write(invocation); } catch (error) { announce(); await gate; throw error; } };
    const a = make(type, rejectedWrite), b = make(type, write);
    const descriptor = { type, payload: { userId: 'A', sessionId: 'same-session', originalDate: '2026-11-28T10:00:00.123Z' } };
    const options = { id: 'same-queue', timestamp: 42 };
    __setMockTransactionAuthorization(() => { throw Object.assign(new Error('Denied A'), { code: 'permission-denied' }); });
    if (dispatch === 'replay') { a.queueOperation(null, 'save', { ...options, descriptor }); await a.persistQueue(); }
    const first = (dispatch === 'direct' ? a.executeWithOfflineHandling(rejectedWrite, 'save', true, descriptor, options) : a.processPendingOperations())
        .then(value => ({ value }), error => ({ error }));
    await waiting;
    // The exact five A attempt tickets are already durably settled. The
    // durable intent remains visible to another dispatcher in this gap.
    expect((await localFirstCache.invalidationRows()).filter(row => row.value?.pending)).toHaveLength(0);
    const original = (await a.outbox.read()).intents.get('same-queue');
    __resetMockFirestoreBehavior(); await b.restorePersistedQueue();
    __setMockTransactionAfterCommit(() => { throw Object.assign(new Error('B applied but acknowledgement lost'), { code: 'unavailable' }); });
    await b.processPendingOperations();
    expect(revision()).toBe(remove ? 2 : 1);
    const receipt = __firestoreState.documents.get('users/A/session_mutations/same-session/receipts/' + (remove ? 'delete' : 'create'));
    expect(receipt).toMatchObject({ changed: true, revision: remove ? 2 : 1 });
    release(); const rejected = await first;
    if (dispatch === 'direct') expect(rejected.error).toMatchObject({ code: 'sync/queued', queueId: 'same-queue' });
    const cold = make(type, write); await cold.restorePersistedQueue(); const disk = await cold.outbox.read();
    expect(disk.acknowledged.has('same-queue')).toBe(false); expect(cold.getPendingCount()).toBe(1);
    expect(disk.intents.get('same-queue').descriptor).toEqual(original.descriptor);
    expect(disk.intents.get('same-queue').timestamp).toBe(original.timestamp);
    expectSessionCacheFences((await localFirstCache.invalidationRows()).filter(row => row.value?.pending), 'A', { sessionId: 'same-session', kind: remove ? 'delete' : 'create' });
    __resetMockFirestoreBehavior(); await cold.processPendingOperations();
    expect(revision()).toBe(remove ? 2 : 1); expect((await cold.outbox.read()).acknowledgements.get('same-queue')).toBe('accepted');
    expect((await localFirstCache.invalidationRows()).filter(row => row.value?.pending)).toHaveLength(0);
    const attempts = __getMockTransactionAttempts(); await cold.processPendingOperations(); expect(__getMockTransactionAttempts()).toBe(attempts);
    const finalCold = make(type, write); await finalCold.restorePersistedQueue(); expect(finalCold.getPendingCount()).toBe(0);
    expect((await finalCold.outbox.read()).acknowledgements.get('same-queue')).toBe('accepted');
});

it.each(['permission-denied', 'unauthenticated', 'invalid-argument', 'failed-precondition'])('keeps a session intent nonterminal after %s in direct execution and replay', async code => {
    const failure = () => { throw Object.assign(new Error('Rejected session attempt'), { code }); };
    const q = make('session.save', failure), descriptor = { type: 'session.save', payload: { userId: 'A', sessionId: 'kept' } };
    await expect(q.executeWithOfflineHandling(failure, 'save', true, descriptor, { id: 'kept', timestamp: 123 }))
        .rejects.toMatchObject({ code: 'sync/queued', queueId: 'kept', cause: { code } });
    const timestamp = (await q.outbox.read()).intents.get('kept').timestamp;
    await q.processPendingOperations();
    const cold = make('session.save', failure); await cold.restorePersistedQueue();
    const disk = await cold.outbox.read(); expect(cold.getPendingCount()).toBe(1); expect(disk.acknowledged.has('kept')).toBe(false);
    expect(disk.intents.get('kept').timestamp).toBe(timestamp); expect(disk.intents.get('kept').descriptor).toEqual(descriptor);
});

it('keeps non-session permanent-error policy and explicit session abandonment separate from receipt proof', async () => {
    const q = make('routines.fetch', () => {});
    const denied = () => { throw Object.assign(new Error('Denied'), { code: 'permission-denied' }); };
    await expect(q.executeWithOfflineHandling(denied, 'load', true, { type: 'routines.fetch', payload: { userId: 'A' } }, { id: 'routine' }))
        .rejects.toMatchObject({ code: 'permission-denied' });
    expect((await q.outbox.read()).acknowledgements.get('routine')).toBe('cancelled');
    await expect(q.executeWithOfflineHandling(() => localFirstCache.withSessionMutation('A', async () => { throw new Error('Unknown commit'); },
        { sessionId: 'unknown', kind: 'create' }), 'save', true, { type: 'session.save', payload: { userId: 'A', sessionId: 'unknown' } }, { id: 'manual' }))
        .rejects.toMatchObject({ code: 'sync/queued' });
    await q.cancelOperation('manual');
    expect((await q.outbox.read()).acknowledgements.get('manual')).toBe('cancelled');
    expectSessionCacheFences((await localFirstCache.invalidationRows()).filter(row => row.value?.pending), 'A', { sessionId: 'unknown', kind: 'create' });
});
