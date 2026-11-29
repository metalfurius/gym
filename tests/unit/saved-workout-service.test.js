import assert from 'node:assert/strict';
import { describe, beforeEach, expect, it, jest } from '@jest/globals';
import { savedWorkoutDocument } from '../fixtures/saved-workout-fixture.js';
import { SavedWorkoutService } from '../../js/utils/saved-workout-service.js';
import { createEditPayload, projectEdit, encodeEditDocument } from '../../js/utils/saved-workout-wire.js';
import { beginAccountSession } from '../../js/utils/account-scope.js';
import {
    clearSavedWorkoutOverlays,
    applySavedWorkoutOverlays,
    savedWorkoutDisplay,
} from '../../js/utils/saved-workout-overlays.js';
import { OfflineManager } from '../../js/utils/offline-manager.js';
import { DurableOutbox } from '../../js/utils/durable-outbox.js';
import { LocalFirstCache } from '../../js/utils/local-first-cache.js';

const makeCache = () => {
    const cache = new LocalFirstCache();
    cache.indexedDbEnabled = false;
    return cache;
};
function setup({ cache = makeCache(), document = savedWorkoutDocument() } = {}) {
    let online = false;
    let uid = 'alice';
    let revision = 0;
    let server = document;
    const receipts = new Map();
    const queue = new OfflineManager({ outbox: new DurableOutbox(cache) });
    queue.setActiveUser(uid);
    queue.checkOnline = () => online;
    const repository = {
        read: jest.fn(async scope => {
            scope.assertCurrent();
            return server;
        }),
        readReceipt: jest.fn(async (scope, sessionId, operationId) => receipts.get(operationId)),
        commit: jest.fn(async (scope, payload, options = {}) => {
            scope.assertCurrent();
            if (receipts.has(payload.operationId)) return receipts.get(payload.operationId);
            if (payload.predecessorOperationId && !receipts.has(payload.predecessorOperationId)) {
                throw new Error('parent missing');
            }
            const same =
                server && JSON.stringify(encodeEditDocument(server).fields) === JSON.stringify(payload.baseline.fields);
            const status = !server ? 'deleted' : options.fenceOnly || !same ? 'conflict' : 'applied';
            if (status === 'applied') {
                server = { ...projectEdit(payload), updateTime: `2026-11-20T10:00:0${++revision}.123456Z` };
            }
            const result = { status, current: server, document: server };
            receipts.set(payload.operationId, result);
            return result;
        }),
    };
    const publish = jest.fn(async () => {});
    const service = new SavedWorkoutService({
        repository,
        cache,
        queue,
        publish,
        getUser: () => (uid ? { uid, getIdToken: async () => 'synthetic-only' } : null),
    });
    return {
        service,
        queue,
        repository,
        cache,
        publish,
        receipts,
        get server() {
            return server;
        },
        get revision() {
            return revision;
        },
        online(value) {
            online = value;
        },
        account(value) {
            uid = value;
            beginAccountSession(value);
            queue.setActiveUser(value);
        },
        remote(value) {
            server = value;
        },
    };
}
beforeEach(() => {
    beginAccountSession('alice');
    clearSavedWorkoutOverlays();
});
const label = value => [{ field: 'label', value }];

describe('saved edits through the actual durable outbox and cache', () => {
    it('resolves only the selected conflicting branch and retains another independent draft', async () => {
        const f = setup();
        const a = await f.service.save(savedWorkoutDocument(), 's1', label('Draft A'));
        const b = await f.service.save(savedWorkoutDocument(), 's1', label('Draft B'));
        const remote = savedWorkoutDocument();
        remote.fields.nombreEntrenamiento.stringValue = 'Remote';
        f.remote(remote);
        f.online(true);
        await f.queue.processPendingOperations();
        expect(f.queue.pendingOperations.every(entry => entry.status === 'conflict')).toBe(true);
        const review = await f.service.reviewConflict('s1', { operationId: a.operationId });
        expect(review.supersede).toEqual([a.operationId]);
        await f.service.save(review.baseline, 's1', label('Resolved A'), { supersede: review.supersede });
        expect(f.queue.pendingOperations.map(entry => entry.id)).toEqual([b.operationId]);
        expect(f.queue.pendingOperations[0].descriptor.payload.changes).toEqual(label('Draft B'));
        expect(f.server.fields.nombreEntrenamiento.stringValue).toBe('Resolved A');
    });
    it('persists before success, restores a marked owner overlay after cold reload, and sends no offline RPC', async () => {
        const f = setup();
        const raw = savedWorkoutDocument();
        const result = await f.service.save(raw, 's1', label('Offline'));
        expect(result.status).toBe('pending');
        expect(f.repository.commit).not.toHaveBeenCalled();
        const restored = setup({ cache: makeCache() });
        const open = await restored.service.open('s1');
        expect(open.pending).toBe(true);
        expect(open.baseline.fields.nombreEntrenamiento.stringValue).toBe('Offline');
        expect(Object.is(open.baseline.fields.unknown.mapValue.fields.negativeZero.doubleValue, -0)).toBe(true);
        const display = applySavedWorkoutOverlays([savedWorkoutDisplay(raw)], 'alice');
        expect(display).toHaveLength(1);
        expect(display[0]).toMatchObject({ id: 's1', nombreEntrenamiento: 'Offline', pendingEdit: true });
        expect(applySavedWorkoutOverlays([savedWorkoutDisplay(raw)], 'bob')[0].nombreEntrenamiento).toBe(
            'Original workout'
        );
    });
    it('does not acknowledge or transmit when durable queue persistence fails', async () => {
        const f = setup();
        f.online(true);
        f.queue.outbox.save = jest.fn(async () => {
            throw new Error('disk full');
        });
        await expect(f.service.save(savedWorkoutDocument(), 's1', label('Retained'))).rejects.toThrow('disk full');
        expect(f.repository.commit).not.toHaveBeenCalled();
        expect(f.publish).not.toHaveBeenCalled();
    });
    it('replays reverse-clock cold chains in explicit predecessor order exactly once', async () => {
        const f = setup();
        const first = await f.service.save(savedWorkoutDocument(), 's1', label('First'));
        const projected = (await f.service.open('s1')).baseline;
        await f.service.save(projected, 's1', [{ field: 'reps', exerciseIndex: 0, setIndex: 0, value: '7' }], {
            predecessorOperationId: first.operationId,
        });
        const original = f.queue.pendingOperations.map(entry => entry.descriptor.payload);
        // Force the parent to sort last in the inherited journal baseline.
        f.queue.pendingOperations[0].timestamp = 200;
        f.queue.pendingOperations[1].timestamp = 100;
        await f.queue.persistQueue();
        f.online(true);
        await f.queue.processPendingOperations();
        expect(f.queue.pendingOperations).toHaveLength(0);
        expect(f.revision).toBe(2);
        expect(f.server.fields.nombreEntrenamiento.stringValue).toBe('First');
        expect(
            f.server.fields.ejercicios.arrayValue.values[0].mapValue.fields.sets.arrayValue.values[0].mapValue.fields
                .reps.integerValue
        ).toBe('7');
        const restored = setup({ cache: makeCache(), document: f.server });
        await restored.queue.restorePersistedQueue();
        expect(restored.queue.pendingOperations).toHaveLength(0);
        assert.deepStrictEqual(
            original.map(payload => projectEdit(payload).fields.unknown),
            original.map(() => savedWorkoutDocument().fields.unknown)
        );
    });
    it('lost response retains the same operation ID, then acknowledges one server application', async () => {
        const f = setup();
        f.online(true);
        const commit = f.repository.commit;
        let lose = true;
        f.repository.commit = jest.fn(async (...args) => {
            const result = await commit(...args);
            if (lose) {
                lose = false;
                throw new Error('network acknowledgement lost');
            }
            return result;
        });
        const saved = await f.service.save(savedWorkoutDocument(), 's1', label('Once'));
        expect(saved.status).toBe('pending');
        expect(f.revision).toBe(1);
        await f.queue.processPendingOperations();
        expect(f.revision).toBe(1);
        expect(f.queue.pendingOperations).toHaveLength(0);
        expect(f.repository.commit.mock.calls.map(call => call[1].operationId)).toEqual([
            saved.operationId,
            saved.operationId,
        ]);
    });
    it('retains concurrent drafts, fences old IDs, and resolves with a fresh operation against current data', async () => {
        const f = setup();
        await f.service.save(savedWorkoutDocument(), 's1', label('Local draft'));
        const changed = savedWorkoutDocument();
        changed.fields.notas.stringValue = 'Other client';
        changed.updateTime = '2026-11-20T11:00:00Z';
        f.remote(changed);
        f.online(true);
        await f.queue.processPendingOperations();
        expect(f.queue.pendingOperations[0].status).toBe('conflict');
        const oldId = f.queue.pendingOperations[0].id;
        const review = await f.service.reviewConflict('s1');
        expect(review.baseline.fields.notas.stringValue).toBe('Other client');
        const result = await f.service.save(review.baseline, 's1', label('Reviewed'), { supersede: review.supersede });
        expect(result.operationId).not.toBe(oldId);
        expect(result.status).toBe('applied');
        expect(f.server.fields.nombreEntrenamiento.stringValue).toBe('Reviewed');
        expect(f.server.fields.notas.stringValue).toBe('Other client');
    });
    it('remote deletion is retained for inspection and never recreated', async () => {
        const f = setup();
        await f.service.save(savedWorkoutDocument(), 's1', label('Keep draft'));
        f.remote(null);
        f.online(true);
        await f.queue.processPendingOperations();
        expect(f.queue.pendingOperations[0].status).toBe('conflict');
        const review = await f.service.reviewConflict('s1');
        expect(review.deleted).toBe(true);
        expect(f.server).toBeNull();
        expect((await f.service.open('s1')).baseline.fields.nombreEntrenamiento.stringValue).toBe('Keep draft');
    });
    it('foreign and unowned edit descriptors cannot execute under the active owner', async () => {
        const f = setup();
        f.online(true);
        const foreign = createEditPayload(savedWorkoutDocument('bob'), {
            userId: 'bob',
            sessionId: 's1',
            operationId: 'edit-foreign-fixture-operation',
            changes: label('Bob'),
        });
        f.queue.queueOperation(null, 'Foreign', { descriptor: { type: 'session.edit', payload: foreign } });
        f.queue.queueOperation(null, 'Unowned', { descriptor: { type: 'session.edit', payload: { sessionId: 's1' } } });
        await f.queue.persistQueue();
        await f.queue.processPendingOperations();
        expect(f.repository.commit).not.toHaveBeenCalled();
        expect(f.queue.pendingOperations).toHaveLength(2);
    });
    it('rejects an A to B to A read and a foreign raw cache document', async () => {
        const f = setup();
        f.online(true);
        let release;
        f.repository.read = async () =>
            new Promise(resolve => {
                release = resolve;
            });
        const pending = f.service.open('s1');
        while (!release) await Promise.resolve();
        f.account('bob');
        f.account('alice');
        release(savedWorkoutDocument());
        await expect(pending).rejects.toMatchObject({ code: 'sync/owner-changed' });
        f.online(false);
        await f.cache.set('saved-workout:raw:v1:alice:s1', {
            ownerId: 'alice',
            document: encodeEditDocument(savedWorkoutDocument('bob')),
        });
        await expect(f.service.open('s1')).rejects.toThrow('document');
    });
    it('detects explicit dependency cycles rather than recursing or trusting a clock', async () => {
        const f = setup();
        const a = createEditPayload(savedWorkoutDocument(), {
            userId: 'alice',
            sessionId: 's1',
            operationId: 'edit-cycle-operation-aaaaaaaa',
            predecessorOperationId: 'edit-cycle-operation-bbbbbbbb',
            changes: label('Cycle A'),
        });
        const b = createEditPayload(savedWorkoutDocument(), {
            userId: 'alice',
            sessionId: 's1',
            operationId: 'edit-cycle-operation-bbbbbbbb',
            predecessorOperationId: a.operationId,
            changes: label('Cycle B'),
        });
        for (const payload of [a, b]) {
            f.queue.queueOperation(null, 'Cycle', {
                id: payload.operationId,
                descriptor: { type: 'session.edit', payload },
            });
        }
        await f.queue.persistQueue();
        await expect(f.service.refresh()).rejects.toThrow('cycle');
        await expect(f.service.replay(a)).rejects.toThrow('cycle');
        expect(f.repository.commit).not.toHaveBeenCalled();
    });
});
