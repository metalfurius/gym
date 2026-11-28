import { beforeEach, describe, expect, it, jest } from '@jest/globals';
import { __resetMockFirebase, __firestoreState } from '../mocks/firebase-state.js';
import { __resetMockFirestoreBehavior, __setMockTransactionAuthorization, __setMockTransactionBeforeCommit,
    __setMockTransactionAfterCommit, __getMockTransactionAttempts, __setMockTransactionReadHandler, __setMockDocumentResultHandler } from '../mocks/firebase-firestore.js';
import { beginAccountSession } from '../../js/utils/account-scope.js';
import { seedSyncProtocol } from '../utils/sync-protocol-fixture.js';
import { LocalFirstCache, localFirstCache, consumeSessionRejectionProof } from '../../js/utils/local-first-cache.js';
import { OfflineManager } from '../../js/utils/offline-manager.js';
import { DurableOutbox } from '../../js/utils/durable-outbox.js';
import { firebaseUsageTracker } from '../../js/utils/firebase-usage-tracker.js';

let user = { uid: 'A' };
jest.unstable_mockModule('../../js/auth.js', () => ({ getCurrentUser: () => user }));
const { writeSessionDocument, recoverSessionInvalidations } = await import('../../js/utils/session-store.js');
const denied = () => Object.assign(new Error('Missing or insufficient permissions'), { code: 'permission-denied' });
const counter = () => __firestoreState.documents.get('users/A/app_data/session_revision').revision;
const pending = async () => (await localFirstCache.invalidationRows()).filter(row => row.value?.pending);
const descriptor = sessionId => ({ type: 'quicklog.save', payload: { userId: 'A', sessionId } });
const manager = () => {
    const q = new OfflineManager({ outbox: new DurableOutbox(new LocalFirstCache()) }); q.setActiveUser('A');
    q.registerOperationHandler('quicklog.save', (payload, invocation) => writeSessionDocument({}, payload.userId, payload.sessionId, { label: payload.sessionId }, { invocation }));
    return q;
};
const execute = (q, sessionId, id = sessionId) => q.executeWithOfflineHandling(
    invocation => writeSessionDocument({}, 'A', sessionId, { label: sessionId }, { invocation }), 'save', true, descriptor(sessionId), { id });

describe('invocation-bound session rejection proof', () => {
    beforeEach(() => {
        jest.restoreAllMocks(); localStorage.clear(); localFirstCache.memoryCache.clear();
        __resetMockFirebase(); __resetMockFirestoreBehavior(); user = { uid: 'A' }; beginAccountSession('A');
        seedSyncProtocol('A', { activated: true });
    });

    it('certifies one explicit SDK rejection, durably settles its own tickets and cancels the matching intent', async () => {
        __setMockTransactionAuthorization(() => { throw denied(); }); const q = manager();
        await expect(execute(q, 'rejected')).rejects.toMatchObject({ code: 'permission-denied' });
        expect(counter()).toBe(0); expect(await pending()).toHaveLength(0);
        expect((await q.outbox.read()).acknowledgements.get('rejected')).toBe('cancelled');
        await localFirstCache.set('daily-hub:A:weekly', { sessions: ['retained'] }, { requireDurable: true });
        expect((await new LocalFirstCache().get('daily-hub:A:weekly')).sessions).toEqual(['retained']);
    });

    it('does not treat an arbitrary permission error from a generic operation as a no-commit certificate', async () => {
        const q = manager();
        await expect(q.executeWithOfflineHandling(() => localFirstCache.withSessionMutation('A', async () => { throw denied(); },
            { sessionId: 'untrusted', kind: 'create' }), 'save', true, descriptor('untrusted'), { id: 'untrusted' }))
            .rejects.toMatchObject({ code: 'sync/queued', queueId: 'untrusted' });
        expect(await pending()).toHaveLength(4); expect((await q.outbox.read()).acknowledged.has('untrusted')).toBe(false);
    });

    it.each(['before', 'after'])('keeps a prior potentially committing SDK callback ambiguous when the later callback is denied (%s commit)', async phase => {
        const hook = ({ attempt }) => attempt === 1 ? 'retry' : undefined;
        if (phase === 'before') __setMockTransactionBeforeCommit(hook); else __setMockTransactionAfterCommit(hook);
        __setMockTransactionAuthorization(({ attempt }) => { if (attempt === 2) throw denied(); });
        const q = manager(); await expect(execute(q, 'ambiguous')).rejects.toMatchObject({ code: 'sync/queued' });
        expect(__getMockTransactionAttempts()).toBe(2); expect(counter()).toBe(phase === 'after' ? 1 : 0);
        expect(await pending()).toHaveLength(4); expect((await q.outbox.read()).acknowledged.has('ambiguous')).toBe(false);
        __resetMockFirestoreBehavior();
        const cold = manager(); await cold.restorePersistedQueue(); await cold.processPendingOperations();
        expect(counter()).toBe(1); expect(await pending()).toHaveLength(0);
        expect((await cold.outbox.read()).acknowledgements.get('ambiguous')).toBe('accepted');
    });

    it('never reuses a certificate when the SDK reuses the same Error for a safe rejection and then an ambiguous failure', async () => {
        const shared = denied(), q = manager(); __setMockTransactionAuthorization(() => { throw shared; });
        await expect(execute(q, 'safe')).rejects.toMatchObject({ code: 'permission-denied' });
        __setMockTransactionBeforeCommit(({ attempt }) => attempt === 1 ? 'retry' : undefined);
        __setMockTransactionAuthorization(({ attempt }) => { if (attempt === 2) throw shared; });
        await expect(execute(q, 'uncertain')).rejects.toMatchObject({ code: 'sync/queued' });
        const disk = await q.outbox.read(); expect(disk.acknowledgements.get('safe')).toBe('cancelled');
        expect(disk.acknowledged.has('uncertain')).toBe(false); expect(await pending()).toHaveLength(4);
    });

    it('does not certify a plain post-commit permission Error reused from an earlier server rejection', async () => {
        const shared = denied(), q = manager(); __setMockTransactionAuthorization(() => { throw shared; });
        await expect(execute(q, 'first-safe')).rejects.toMatchObject({ code: 'permission-denied' });
        expect(shared.name).toBe('Error');
        __setMockTransactionAuthorization(null); __setMockTransactionAfterCommit(() => { throw shared; });
        await expect(execute(q, 'post-commit')).rejects.toMatchObject({ code: 'sync/queued' });
        expect(counter()).toBe(1); expect(await pending()).toHaveLength(4);
        const disk = await q.outbox.read(); expect(disk.acknowledgements.get('first-safe')).toBe('cancelled');
        expect(disk.acknowledged.has('post-commit')).toBe(false);
        __resetMockFirestoreBehavior(); const cold = manager(); await cold.restorePersistedQueue(); await cold.processPendingOperations();
        expect(counter()).toBe(1); expect(await pending()).toHaveLength(0); expect(cold.getPendingCount()).toBe(0);
    });

    it('refuses to recertify the exact SDK FirebaseError object from an earlier invocation after a later commit', async () => {
        const firstInvocation = {}; let sdkFailure;
        __setMockTransactionAuthorization(() => { throw denied(); });
        try { await writeSessionDocument({}, 'A', 'first-certified', {}, { invocation: firstInvocation }); }
        catch (error) { sdkFailure = error.cause.cause; }
        expect(sdkFailure.name).toBe('FirebaseError');
        __setMockTransactionAuthorization(null); __setMockTransactionAfterCommit(() => { throw sdkFailure; });
        const q = manager(); await expect(execute(q, 'sdk-object-reused')).rejects.toMatchObject({ code: 'sync/queued' });
        expect(counter()).toBe(1); expect(await pending()).toHaveLength(4);
        expect((await q.outbox.read()).acknowledged.has('sdk-object-reused')).toBe(false);
        __resetMockFirestoreBehavior(); await q.processPendingOperations();
        expect(counter()).toBe(1); expect(await pending()).toHaveLength(0);
    });

    it('keeps a read denial after a lost committed response ambiguous until an exact receipt can be recovered', async () => {
        __setMockTransactionAfterCommit(({ attempt }) => attempt === 1 ? 'retry' : undefined);
        __setMockTransactionReadHandler(({ attempt, snapshot }) => { if (attempt === 2) throw denied(); return snapshot; });
        const q = manager(); await expect(execute(q, 'read-failed')).rejects.toMatchObject({ code: 'sync/queued' });
        expect(counter()).toBe(1); expect(await pending()).toHaveLength(4);
        expect((await q.outbox.read()).acknowledged.has('read-failed')).toBe(false);
        __resetMockFirestoreBehavior(); __setMockDocumentResultHandler(() => { throw new Error('Receipt read unavailable'); });
        expect(await recoverSessionInvalidations({}, 'A')).toBe(0); expect(await pending()).toHaveLength(4);
        __setMockDocumentResultHandler(null); expect(await recoverSessionInvalidations({}, 'A')).toBe(4);
        await q.processPendingOperations(); expect(counter()).toBe(1); expect(q.getPendingCount()).toBe(0);
    });

    it('does not cancel an already-applied queued intent when receipt recovery cleared its older tickets and replay reads are denied', async () => {
        const q = manager();
        __setMockTransactionAfterCommit(() => { throw Object.assign(new Error('Commit acknowledgement lost'), { code: 'unavailable' }); });
        await expect(execute(q, 'recovered-before-denial')).rejects.toMatchObject({ code: 'sync/queued' });
        expect(counter()).toBe(1);
        __resetMockFirestoreBehavior(); expect(await recoverSessionInvalidations({}, 'A')).toBe(4);
        __setMockTransactionReadHandler(() => { throw Object.assign(new Error('Read no longer allowed'), { code: 'permission-denied', name: 'FirebaseError' }); });
        await q.processPendingOperations();
        const disk = await q.outbox.read();
        expect({ revision: counter(), terminal: disk.acknowledgements.get('recovered-before-denial') || null, pending: q.getPendingCount() })
            .toEqual({ revision: 1, terminal: null, pending: 1 });
        __resetMockFirestoreBehavior(); await q.processPendingOperations();
        expect(counter()).toBe(1); expect((await q.outbox.read()).acknowledgements.get('recovered-before-denial')).toBe('accepted');
    });

    it('keeps a cold intent after SDK success and unknown outbox ACK when subsequent replay reads are denied', async () => {
        const q = manager(), append = q.outbox.storage.append.bind(q.outbox.storage);
        q.outbox.storage.append = events => {
            if (events.some(event => event.kind === 'ack' && event.id === 'ack-unknown')) throw new Error('Outbox ACK outcome unavailable');
            return append(events);
        };
        await execute(q, 'ack-unknown'); expect(counter()).toBe(1); expect(await pending()).toHaveLength(0);
        const original = (await q.outbox.read()).intents.get('ack-unknown');
        const cold = manager(); await cold.restorePersistedQueue();
        __setMockTransactionReadHandler(() => { throw Object.assign(new Error('Read denied after saved'), { code: 'permission-denied', name: 'FirebaseError' }); });
        await cold.processPendingOperations();
        const disk = await cold.outbox.read();
        expect(disk.acknowledged.has('ack-unknown')).toBe(false); expect(cold.getPendingCount()).toBe(1);
        expect(disk.intents.get('ack-unknown').descriptor).toEqual(original.descriptor);
        expect(disk.intents.get('ack-unknown').timestamp).toBe(original.timestamp);
        __resetMockFirestoreBehavior(); await cold.processPendingOperations();
        expect(counter()).toBe(1); expect((await cold.outbox.read()).acknowledgements.get('ack-unknown')).toBe('accepted');
    });

    it('does not classify a legacy already-existing session as a rejected intent when its no-op receipt write is denied', async () => {
        __firestoreState.documents.set('users/A/sesiones_entrenamiento/legacy-existing', { label: 'Legacy retained' });
        __setMockTransactionAuthorization(() => { throw denied(); }); const q = manager();
        await expect(execute(q, 'legacy-existing')).rejects.toMatchObject({ code: 'sync/queued' });
        expect(counter()).toBe(0); expect((await q.outbox.read()).acknowledged.has('legacy-existing')).toBe(false);
        __resetMockFirestoreBehavior(); await q.processPendingOperations();
        expect(counter()).toBe(0); expect((await q.outbox.read()).acknowledgements.get('legacy-existing')).toBe('accepted');
    });

    it('certifies a rejected delete without deleting its document, advancing revision or affecting another mutation kind', async () => {
        await writeSessionDocument({}, 'A', 'retained', {}); const q = manager();
        __setMockTransactionAuthorization(() => { throw denied(); });
        await expect(q.executeWithOfflineHandling(invocation => writeSessionDocument({}, 'A', 'retained', null, { remove: true, invocation }),
            'delete', true, { type: 'session.delete', payload: { userId: 'A', sessionId: 'retained' } }, { id: 'delete-rejected' }))
            .rejects.toMatchObject({ code: 'permission-denied' });
        expect(counter()).toBe(1); expect(await pending()).toHaveLength(0);
        expect(__firestoreState.documents.has('users/A/sesiones_entrenamiento/retained')).toBe(true);
        expect((await q.outbox.read()).acknowledgements.get('delete-rejected')).toBe('cancelled');
    });

    it('binds concurrent promises and reused errors to their exact dispatch, owner, ID and kind, and consumes proof once', async () => {
        const shared = denied(), first = {}, second = {}; __setMockTransactionAuthorization(() => { throw shared; });
        const results = await Promise.allSettled([
            writeSessionDocument({}, 'A', 'one', {}, { invocation: first }), writeSessionDocument({}, 'A', 'two', {}, { invocation: second }),
        ]);
        const a = results[0].reason, b = results[1].reason;
        expect(a).not.toBe(b); expect(a.cause).not.toBe(b.cause);
        expect(consumeSessionRejectionProof(a, 'A', 'one', 'create', second)).toBe(false);
        expect(consumeSessionRejectionProof(a, 'B', 'one', 'create', first)).toBe(false);
        expect(consumeSessionRejectionProof(a, 'A', 'two', 'create', first)).toBe(false);
        expect(consumeSessionRejectionProof(a, 'A', 'one', 'delete', first)).toBe(false);
        expect(consumeSessionRejectionProof(a, 'A', 'one', 'create', first)).toBe(true);
        expect(consumeSessionRejectionProof(a, 'A', 'one', 'create', first)).toBe(false);
        expect(consumeSessionRejectionProof(b, 'A', 'two', 'create', second)).toBe(true);
    });

    it('does not transfer an unconsumed old wrapper to a later post-commit presentation failure', async () => {
        const oldInvocation = {}; let old;
        __setMockTransactionAuthorization(() => { throw denied(); });
        try { await writeSessionDocument({}, 'A', 'same-id', {}, { invocation: oldInvocation }); } catch (error) { old = error; }
        __resetMockFirestoreBehavior(); const q = manager();
        await expect(q.executeWithOfflineHandling(async invocation => {
            await writeSessionDocument({}, 'A', 'same-id', {}, { invocation }); throw old;
        }, 'save', true, descriptor('same-id'), { id: 'new-dispatch' })).rejects.toMatchObject({ code: 'sync/queued' });
        expect(counter()).toBe(1); expect((await q.outbox.read()).acknowledged.has('new-dispatch')).toBe(false);
    });

    it.each(['unknown', 'committed'])('invalidates an earlier rejection when the SAME dispatch makes a later %s mutation and rethrows its old wrapper', async outcome => {
        const q = manager();
        await expect(q.executeWithOfflineHandling(async invocation => {
            let old;
            __setMockTransactionAuthorization(() => { throw denied(); });
            try { await writeSessionDocument({}, 'A', 'same-dispatch', {}, { invocation }); } catch (error) { old = error; }
            __setMockTransactionAuthorization(null);
            if (outcome === 'unknown') __setMockTransactionBeforeCommit(() => { throw Object.assign(new Error('Unknown later commit'), { code: 'unavailable' }); });
            try { await writeSessionDocument({}, 'A', 'same-dispatch', {}, { invocation }); } catch { /* Keep the later attempt unknown. */ }
            throw old;
        }, 'save', true, descriptor('same-dispatch'), { id: 'same-dispatch' })).rejects.toMatchObject({ code: 'sync/queued' });
        expect((await q.outbox.read()).acknowledged.has('same-dispatch')).toBe(false);
        expect(counter()).toBe(outcome === 'committed' ? 1 : 0); expect(await pending()).toHaveLength(outcome === 'unknown' ? 4 : 0);
        __resetMockFirestoreBehavior(); const cold = manager(); await cold.restorePersistedQueue(); await cold.processPendingOperations();
        expect(counter()).toBe(1); expect(await pending()).toHaveLength(0);
        expect((await cold.outbox.read()).acknowledgements.get('same-dispatch')).toBe('accepted');
    });

    it('does not certify a permission-shaped metrics error after SDK success and recovers by the exact receipt', async () => {
        const q = manager(); jest.spyOn(firebaseUsageTracker, 'trackWrite').mockImplementationOnce(() => { throw denied(); });
        await expect(execute(q, 'metrics')).rejects.toMatchObject({ code: 'sync/queued' });
        expect(counter()).toBe(1); expect(await pending()).toHaveLength(4);
        jest.restoreAllMocks(); expect(await recoverSessionInvalidations({}, 'A')).toBe(4);
        await q.processPendingOperations(); expect(counter()).toBe(1); expect(q.getPendingCount()).toBe(0);
    });

    it('leaves the older unknown attempt of the same ID pending after a new definitive denial', async () => {
        const q = manager(); __setMockTransactionBeforeCommit(() => { throw Object.assign(new Error('Lost transport'), { code: 'unavailable' }); });
        await expect(execute(q, 'same')).rejects.toMatchObject({ code: 'sync/queued' });
        __setMockTransactionBeforeCommit(null); __setMockTransactionAuthorization(() => { throw denied(); });
        await expect(execute(q, 'same')).rejects.toMatchObject({ code: 'sync/queued' });
        expect(counter()).toBe(0); expect(await pending()).toHaveLength(4); expect((await q.outbox.read()).acknowledged.has('same')).toBe(false);
        __resetMockFirestoreBehavior(); const cold = manager(); await cold.restorePersistedQueue(); await cold.processPendingOperations();
        expect(counter()).toBe(1); expect(await pending()).toHaveLength(0);
    });

    it('does not assume an older unidentified account barrier belongs to a different intent', async () => {
        await expect(localFirstCache.withSessionMutation('A', async () => { throw new Error('Unidentified older work'); })).rejects.toThrow();
        __setMockTransactionAuthorization(() => { throw denied(); }); const q = manager();
        await expect(execute(q, 'new-known')).rejects.toMatchObject({ code: 'sync/queued' });
        expect(await pending()).toHaveLength(4); expect((await q.outbox.read()).acknowledged.has('new-known')).toBe(false);
    });

    it('settles a definitive S2 rejection while an unrelated S1 unknown remains fenced, including after S2 later succeeds', async () => {
        const q = manager(); __setMockTransactionBeforeCommit(() => { throw Object.assign(new Error('Unknown S1'), { code: 'unavailable' }); });
        await expect(execute(q, 'S1')).rejects.toMatchObject({ code: 'sync/queued' });
        __setMockTransactionBeforeCommit(null); __setMockTransactionAuthorization(() => { throw denied(); });
        await expect(execute(q, 'S2')).rejects.toMatchObject({ code: 'permission-denied' });
        expect(new Set((await pending()).map(row => row.value.mutation.sessionId))).toEqual(new Set(['S1']));
        __resetMockFirestoreBehavior(); await writeSessionDocument({}, 'A', 'S2', {});
        expect(await pending()).toHaveLength(4); expect(await localFirstCache.getEntry('daily-hub:A:weekly')).toBeNull();
    });

    it('certifies the post-preflight owner assertion before any SDK callback while preserving an older unknown barrier', async () => {
        await expect(localFirstCache.withSessionMutation('A', async () => { throw new Error('Unknown older'); }, { sessionId: 'older', kind: 'create' })).rejects.toThrow();
        const original = localFirstCache.writeInvalidation.bind(localFirstCache); let changed = false;
        jest.spyOn(localFirstCache, 'writeInvalidation').mockImplementation(async record => {
            const result = await original(record);
            if (!changed && record.pending && record.mutation?.sessionId === 'ABA') { changed = true; beginAccountSession('B'); beginAccountSession('A'); }
            return result;
        });
        const invocation = {}; let failure;
        try { await writeSessionDocument({}, 'A', 'ABA', {}, { invocation }); } catch (error) { failure = error; }
        expect(__getMockTransactionAttempts()).toBe(0); expect(failure.code).toBe('sync/owner-changed');
        expect(consumeSessionRejectionProof(failure, 'A', 'ABA', 'create', invocation)).toBe(false);
        expect(new Set((await pending()).map(row => row.value.mutation.sessionId))).toEqual(new Set(['older']));
    });

    it('retains the durable intent when rejected-ticket settlement cannot be verified, and a cold retry recovers by receipt', async () => {
        const q = manager(), original = localFirstCache.writeInvalidation.bind(localFirstCache);
        const spy = jest.spyOn(localFirstCache, 'writeInvalidation').mockImplementation(record => {
            if (!record.pending && record.barrierId) throw new Error('Injected settlement storage failure');
            return original(record);
        });
        __setMockTransactionAuthorization(() => { throw denied(); });
        await expect(execute(q, 'settlement')).rejects.toMatchObject({ code: 'sync/queued' });
        expect((await q.outbox.read()).acknowledged.has('settlement')).toBe(false); expect(await pending()).toHaveLength(4);
        spy.mockRestore(); __resetMockFirestoreBehavior();
        const cold = manager(); await cold.restorePersistedQueue(); await cold.processPendingOperations();
        expect(counter()).toBe(1); expect(await pending()).toHaveLength(0); expect(cold.getPendingCount()).toBe(0);
    });
});
