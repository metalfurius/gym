import { webcrypto } from 'node:crypto';
import { TextEncoder } from 'node:util';
import { beforeAll, beforeEach, describe, expect, it } from '@jest/globals';
import { createSavedWorkoutRestFixture } from '../fixtures/saved-workout-rest-fixture.js';
import { createSavedWorkoutRepository, hasSavedEditNoCommitProof } from '../../js/utils/saved-workout-repository.js';
import { createEditPayload } from '../../js/utils/saved-workout-wire.js';
import { SavedWorkoutService } from '../../js/utils/saved-workout-service.js';
import { LocalFirstCache } from '../../js/utils/local-first-cache.js';
import { OfflineManager } from '../../js/utils/offline-manager.js';
import { DurableOutbox } from '../../js/utils/durable-outbox.js';
import { beginAccountSession } from '../../js/utils/account-scope.js';
import { expectSessionCacheFences } from '../utils/session-cache-fences.js';

const uid = 'mock-user-1';
const user = { uid, getIdToken: async () => 'synthetic-request-only' };
const scope = { ...user, assertCurrent: () => {} };
const failure = promise => promise.then(() => { throw new Error('Expected failure'); }, error => error);
const rows = async cache => (await cache.invalidationRows()).filter(row => row.value?.pending);
const response = result => ({ status: result.status, ok: result.status === 200, json: async () => result.body });
function setup() {
    const fixture = createSavedWorkoutRestFixture();
    let mode = 'normal';
    let posts = 0;
    const repository = createSavedWorkoutRepository({
        projectId: 'gymm-178fb',
        fetchImpl: async (url, options) => {
            if (options.method === 'POST') {
                posts++;
                if (mode === 'denied') return response({ status: 403, body: { error: { code: 403, status: 'PERMISSION_DENIED' } } });
                if (mode === 'contention') return response({ status: 409, body: { error: { code: 409, status: 'ABORTED' } } });
                if (mode === 'forged') throw Object.assign(new Error('forged flags'), { status: 403, code: 'permission-denied', noCommit: true });
                if (mode === 'malformed-denial') return response({ status: 403, body: { error: { code: 403, status: 'UNAVAILABLE' } } });
                if (mode === 'lost-ack') { fixture.handle(url, options); return response({ status: 503, body: { error: { code: 503, status: 'UNAVAILABLE' } } }); }
                if (mode === 'malformed-ack') { fixture.handle(url, options); return response({ status: 200, body: {} }); }
            }
            return response(fixture.handle(url, options));
        },
    });
    const payload = async (operationId = 'edit-attempt-original-operation') => createEditPayload(await repository.read(scope, 's1'), {
        userId: uid, sessionId: 's1', operationId, changes: [{ field: 'label', value: operationId }],
    });
    return { fixture, repository, payload, setMode: value => { mode = value; }, get posts() { return posts; } };
}
beforeAll(() => {
    globalThis.TextEncoder = TextEncoder;
    Object.defineProperty(crypto, 'subtle', { configurable: true, value: webcrypto.subtle });
});
beforeEach(() => { localStorage.clear(); beginAccountSession(uid); });

describe('saved edit invocation-bound attempt evidence', () => {
    it('binds a validated atomic rejection to only its owner and exact invocation', async () => {
        const x = setup(), payload = await x.payload(), invocation = {};
        x.setMode('denied');
        const error = await failure(x.repository.commit(scope, payload, { invocation }));
        expect(x.posts).toBe(1);
        expect(x.fixture.revision).toBe(0);
        expect(hasSavedEditNoCommitProof(error, uid, invocation)).toBe(true);
        expect(hasSavedEditNoCommitProof(error, 'foreign-owner', invocation)).toBe(false);
        expect(hasSavedEditNoCommitProof(error, uid, {})).toBe(false);
        expect(hasSavedEditNoCommitProof({ ...error }, uid, invocation)).toBe(false);
    });
    it('certifies a failure before a Commit is dispatched, without a backend write', async () => {
        const x = setup(), payload = await x.payload(), invocation = {};
        const error = await failure(x.repository.commit({ ...scope, getIdToken: async () => { throw new Error('token unavailable'); } }, payload, { invocation }));
        expect(x.posts).toBe(0);
        expect(hasSavedEditNoCommitProof(error, uid, invocation)).toBe(true);
    });
    it('all four explicit contention rejections remain a no-commit attempt and retain the original operation', async () => {
        const x = setup(), payload = await x.payload(), invocation = {};
        const before = JSON.stringify(payload);
        x.setMode('contention');
        const error = await failure(x.repository.commit(scope, payload, { invocation }));
        expect(error.code).toBe('saved-edit/busy');
        expect(x.posts).toBe(4);
        expect(x.fixture.revision).toBe(0);
        expect(JSON.stringify(payload)).toBe(before);
        expect(hasSavedEditNoCommitProof(error, uid, invocation)).toBe(true);
    });
    for (const mode of ['forged', 'malformed-denial', 'lost-ack', 'malformed-ack']) {
        it('keeps uncertainty for ' + mode + ' and cannot forge cleanup through error properties', async () => {
            const x = setup(), payload = await x.payload(), invocation = {};
            x.setMode(mode);
            const error = await failure(x.repository.commit(scope, payload, { invocation }));
            expect(hasSavedEditNoCommitProof(error, uid, invocation)).toBe(false);
            if (mode === 'lost-ack' || mode === 'malformed-ack') {
                expect(x.fixture.revision).toBe(1);
                x.setMode('normal');
                expect((await x.repository.commit(scope, payload, { invocation: {} })).replayed).toBe(true);
                expect(x.fixture.revision).toBe(1);
            } else expect(x.fixture.revision).toBe(0);
        });
    }
    it('cleans only the current rejected edit attempt and preserves a different unknown operation on the same session', async () => {
        const x = setup(), first = await x.payload(), second = await x.payload('edit-attempt-second-operation');
        const cache = new LocalFirstCache(); cache.indexedDbEnabled = false;
        const queue = new OfflineManager({ outbox: new DurableOutbox(cache) }); queue.setActiveUser(uid);
        const service = new SavedWorkoutService({ repository: x.repository, cache, queue, getUser: () => user, publish: async () => {} });
        const mutation = { sessionId: 's1', kind: 'edit', operationId: first.operationId };
        await expect(cache.withSessionMutation(uid, async () => { throw new Error('unknown earlier attempt'); }, mutation)).rejects.toThrow();
        expectSessionCacheFences(await rows(cache), uid, mutation);
        x.setMode('denied');
        await expect(service.replay(first)).rejects.toThrow();
        expectSessionCacheFences(await rows(cache), uid, mutation);
        x.setMode('normal');
        await service.replay(second);
        expect(x.fixture.revision).toBe(1);
        expectSessionCacheFences(await rows(cache), uid, mutation);
        await expect(service.replay(first)).rejects.toMatchObject({ code: 'sync/conflict' });
        expect(await rows(cache)).toHaveLength(0);
        expect(x.fixture.revision).toBe(1);
    });
    it('a lone certified rejection releases all five cache fences while its durable edit intent stays unacknowledged', async () => {
        const x = setup(), payload = await x.payload();
        const cache = new LocalFirstCache(); cache.indexedDbEnabled = false;
        const queue = new OfflineManager({ outbox: new DurableOutbox(cache) }); queue.setActiveUser(uid);
        const id = queue.queueOperation(null, 'owned edit', { id: payload.operationId, descriptor: { type: 'session.edit', payload } });
        await queue.persistQueue();
        const service = new SavedWorkoutService({ repository: x.repository, cache, queue, getUser: () => user, publish: async () => {} });
        x.setMode('denied'); await expect(service.replay(payload)).rejects.toThrow();
        expect(await rows(cache)).toHaveLength(0);
        const disk = await queue.outbox.read();
        expect(disk.intents.get(id).descriptor.payload).toEqual(payload);
        expect(disk.acknowledged.has(id)).toBe(false);
    });
    it('permanent dispatcher errors retain the edit ID and original payload for cold replay', async () => {
        const x = setup(), payload = await x.payload();
        const cache = new LocalFirstCache(); cache.indexedDbEnabled = false;
        const queue = new OfflineManager({ outbox: new DurableOutbox(cache) }); queue.setActiveUser(uid); queue.checkOnline = () => true;
        const id = queue.queueOperation(null, 'owned edit', { id: payload.operationId, descriptor: { type: 'session.edit', payload } });
        await queue.persistQueue();
        queue.registerOperationHandler('session.edit', async () => { throw Object.assign(new Error('Missing or insufficient permissions'), { code: 'permission-denied' }); });
        await queue.processPendingOperations();
        const disk = await queue.outbox.read();
        expect(disk.intents.get(id).descriptor.payload).toEqual(payload);
        expect(disk.acknowledged.has(id)).toBe(false);
        const cold = new OfflineManager({ outbox: new DurableOutbox(cache) }); cold.setActiveUser(uid); await cold.restorePersistedQueue();
        expect(cold.pendingOperations.find(entry => entry.id === id).descriptor.payload).toEqual(payload);
    });
});
