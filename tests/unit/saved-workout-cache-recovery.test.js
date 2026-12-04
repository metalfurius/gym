import { beforeEach, describe, expect, it, jest } from '@jest/globals';
import { setCurrentUser, getCurrentUser } from '../../js/utils/auth-state.js';
import { beginAccountSession } from '../../js/utils/account-scope.js';
import { localFirstCache } from '../../js/utils/local-first-cache.js';
import { __firestoreState } from '../mocks/firebase-state.js';

jest.unstable_mockModule('../../js/auth.js', () => ({ getCurrentUser }));
jest.unstable_mockModule('../../js/utils/auth-state.js', () => ({ getCurrentUser }));
const { recoverSessionInvalidations } = await import('../../js/utils/session-store.js');

const first = { sessionId: 'same-session', kind: 'edit', operationId: 'edit-unknown-first-operation' };
const second = { ...first, operationId: 'edit-known-second-operation' };
const receipt = operationId => ({
    sessionId: 'same-session',
    operationId,
    kind: 'edit',
    status: 'applied',
    intentHash: 'a'.repeat(64),
    afterHash: 'b'.repeat(64),
    revision: 2,
    baseUpdateTime: '2026-11-20T10:00:00Z',
    predecessorOperationId: null,
    proof: [],
});
beforeEach(async () => {
    setCurrentUser({ uid: 'alice' });
    beginAccountSession('alice');
    __firestoreState.documents.clear();
    localFirstCache.indexedDbEnabled = false;
    await localFirstCache.clearAll();
});
describe('immutable edit receipt cache recovery', () => {
    it('does not settle another operation for the same session, then uses the matching server receipt', async () => {
        await expect(
            localFirstCache.withSessionMutation(
                'alice',
                async () => {
                    throw new Error('ack unknown');
                },
                first
            )
        ).rejects.toThrow();
        __firestoreState.documents.set(`users/alice/session_edits/${second.operationId}`, receipt(second.operationId));
        expect(await recoverSessionInvalidations({}, 'alice')).toBe(0);
        __firestoreState.documents.set(`users/alice/session_edits/${first.operationId}`, receipt(first.operationId));
        expect(await recoverSessionInvalidations({}, 'alice')).toBe(5);
        await expect(
            localFirstCache.set('history:alice:page:1', { sessions: [] }, { requireDurable: true })
        ).resolves.toBeTruthy();
    });
    it('a strict rejection receipt fences the old intent without accepting another owner or forged identity', async () => {
        await expect(
            localFirstCache.withSessionMutation(
                'alice',
                async () => {
                    throw new Error('ack unknown');
                },
                first
            )
        ).rejects.toThrow();
        const path = `users/alice/session_edits/${first.operationId}`;
        __firestoreState.documents.set(path, { ...receipt(first.operationId), operationId: second.operationId });
        expect(await recoverSessionInvalidations({}, 'alice')).toBe(0);
        __firestoreState.documents.set(path, { ...receipt(first.operationId), status: 'deleted', afterHash: null });
        setCurrentUser({ uid: 'bob' });
        beginAccountSession('bob');
        expect(await recoverSessionInvalidations({}, 'alice')).toBe(0);
        setCurrentUser({ uid: 'alice' });
        beginAccountSession('alice');
        expect(await recoverSessionInvalidations({}, 'alice')).toBe(5);
    });
});
