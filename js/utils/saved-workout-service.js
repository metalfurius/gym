import { createSecureId } from './secure-id.js';
import { captureAccountScope, isAccountScopeCurrent, getAccountOwnerId } from './account-scope.js';
import {
    createEditPayload,
    decodeEditDocument,
    decodeEditPayload,
    encodeEditDocument,
    projectEdit,
} from './saved-workout-wire.js';
import { SavedEditConflict, hasSavedEditNoCommitProof } from './saved-workout-repository.js';
import { setSavedWorkoutOverlays } from './saved-workout-overlays.js';
import { assertWorkoutDocument } from './saved-workout-patch.js';

const rawKey = (uid, id) => `saved-workout:raw:v1:${uid}:${encodeURIComponent(id)}`;
export class SavedWorkoutService {
    constructor({ repository, queue, cache, getUser, publish }) {
        Object.assign(this, { repository, queue, cache, getUser, publish });
        this.acknowledged = new Set();
        queue.registerOperationHandler('session.edit', payload => this.replay(payload));
    }
    scope() {
        const user = this.getUser();
        if (!user?.uid || user.uid !== getAccountOwnerId()) throw new Error('Sign in before editing a workout');
        const scope = captureAccountScope(user.uid, { mutations: false });
        const assertCurrent = () => {
            if (!isAccountScopeCurrent(scope, this.getUser()?.uid)) {
                const error = new Error('Account changed during saved edit');
                error.code = 'sync/owner-changed';
                throw error;
            }
        };
        return { uid: user.uid, assertCurrent, getIdToken: () => user.getIdToken() };
    }
    entries(uid, id) {
        return this.queue.pendingOperations.filter(
            entry =>
                !this.acknowledged.has(entry.id) &&
                entry.descriptor?.type === 'session.edit' &&
                entry.descriptor.payload?.userId === uid &&
                (!id || entry.descriptor.payload.sessionId === id)
        );
    }
    projectDraft(payload) {
        return projectEdit(payload);
    }
    async refresh() {
        const scope = this.scope();
        await this.queue.restorePersistedQueue();
        scope.assertCurrent();
        const overlays = new Map();
        // Follow explicit predecessor edges, never wall-clock or random ID order.
        const entries = this.entries(scope.uid);
        const pending = [...entries];
        const emitted = new Set();
        while (pending.length) {
            const index = pending.findIndex(
                entry =>
                    !entry.descriptor.payload.predecessorOperationId ||
                    emitted.has(entry.descriptor.payload.predecessorOperationId) ||
                    !entries.some(
                        parent =>
                            parent.descriptor.payload.operationId === entry.descriptor.payload.predecessorOperationId
                    )
            );
            if (index < 0) throw new Error('Invalid saved edit dependency cycle');
            const [entry] = pending.splice(index, 1);
            const payload = entry.descriptor.payload;
            const document = projectEdit(payload);
            const previous = overlays.get(payload.sessionId);
            const branch = previous && payload.predecessorOperationId !== previous.operationId;
            overlays.set(payload.sessionId, {
                document,
                operationId: payload.operationId,
                conflict: branch || entry.status === 'conflict' || previous?.conflict === true,
                entry,
                drafts: [...(previous?.drafts || []), entry],
            });
            emitted.add(payload.operationId);
        }
        setSavedWorkoutOverlays(scope.uid, overlays);
        return overlays;
    }
    async open(sessionId, { server = false } = {}) {
        const scope = this.scope();
        const overlays = await this.refresh();
        scope.assertCurrent();
        const overlay = overlays.get(sessionId);
        if (overlay && !server) return { ...overlay, baseline: overlay.document, pending: true };
        let document;
        if (this.queue.checkOnline()) {
            document = await this.repository.read(scope, sessionId);
            scope.assertCurrent();
            if (document) {
                await this.cache.set(
                    rawKey(scope.uid, sessionId),
                    { ownerId: scope.uid, document: encodeEditDocument(document) },
                    {
                        ifCurrent: () => {
                            try {
                                scope.assertCurrent();
                                return true;
                            } catch {
                                return false;
                            }
                        },
                    }
                );
            }
        } else {
            const value = await this.cache.get(rawKey(scope.uid, sessionId), { allowStale: true });
            scope.assertCurrent();
            if (value?.ownerId === scope.uid) document = decodeEditDocument(value.document);
            if (!document) throw new Error('Connect once to load the raw saved workout before editing offline');
        }
        if (!document) return { deleted: true, baseline: overlay?.document || null };
        assertWorkoutDocument(document, scope.uid, sessionId);
        return { baseline: document, pending: false, operationId: null };
    }
    async save(baseline, sessionId, changes, { predecessorOperationId = null, supersede = [] } = {}) {
        const scope = this.scope();
        for (const oldId of supersede) {
            scope.assertCurrent();
            const entry = this.entries(scope.uid, sessionId).find(item => item.id === oldId);
            if (entry && !(await this.repository.readReceipt(scope, sessionId, entry.descriptor.payload.operationId))) {
                throw new Error('Review and fence every previous draft online before resolving');
            }
        }
        const payload = createEditPayload(baseline, {
            userId: scope.uid,
            sessionId,
            operationId: createSecureId('edit'),
            changes,
            predecessorOperationId,
        });
        const id = this.queue.queueOperation(null, 'Saved workout edit', {
            id: payload.operationId,
            descriptor: { type: 'session.edit', payload },
        });
        try {
            await this.queue.persistQueue();
        } catch (error) {
            // No durable acknowledgement and no RPC. Keep the UI draft, and
            // do not let this volatile entry acquire meaning as a queued save.
            this.queue.pendingOperations = this.queue.pendingOperations.filter(entry => entry.id !== id);
            throw error;
        }
        scope.assertCurrent();
        for (const oldId of supersede) {
            scope.assertCurrent();
            const entry = this.entries(scope.uid, sessionId).find(item => item.id === oldId);
            if (entry && entry.id !== id) await this.queue.acknowledgeOperation(entry.id);
        }
        await this.refresh();
        await this.publish(
            { userId: scope.uid, sessionId, kind: 'edit', source: 'saved_editor', pending: true },
            { invalidationVerified: true }
        );
        if (this.queue.checkOnline()) await this.queue.processPendingOperations();
        scope.assertCurrent();
        await this.refresh();
        const queued = this.entries(scope.uid, sessionId).find(entry => entry.id === id);
        return { status: queued?.status === 'conflict' ? 'conflict' : queued ? 'pending' : 'applied', operationId: id };
    }
    async replay(payload, ancestors = new Set()) {
        const scope = this.scope();
        if (payload?.userId !== scope.uid) {
            const error = new Error('Saved edit owner changed');
            error.code = 'sync/owner-changed';
            throw error;
        }
        const intent = decodeEditPayload(payload);
        payload = createEditPayload(intent.baseline, { ...payload, changes: intent.changes });
        if (ancestors.has(payload.operationId)) throw new Error('Invalid saved edit dependency cycle');
        const chain = new Set([...ancestors, payload.operationId]);
        const parent = this.entries(scope.uid, payload.sessionId).find(
            entry => entry.descriptor.payload.operationId === payload.predecessorOperationId
        );
        if (parent) {
            try {
                await this.replay(parent.descriptor.payload, chain);
                await this.queue.acknowledgeOperation(parent.id);
            } catch (error) {
                if (error.code !== 'sync/conflict') throw error;
                await this.queue.markConflict(parent.id, error);
            }
        }
        const invocation = {};
        const result = await this.cache.withSessionMutation(
            scope.uid, () => this.repository.commit(scope, payload, { invocation }),
            { sessionId: payload.sessionId, kind: 'edit', operationId: payload.operationId },
            { isNoCommitError: error => hasSavedEditNoCommitProof(error, scope.uid, invocation) }
        );
        scope.assertCurrent();
        if (result.status !== 'applied') {
            throw new SavedEditConflict(result.current ? 'conflict' : 'deleted', result.current);
        }
        this.acknowledged.add(payload.operationId);
        if (result.document) {
            await this.cache.set(
                rawKey(scope.uid, payload.sessionId),
                { ownerId: scope.uid, document: encodeEditDocument(result.document) },
                {
                    ifCurrent: () => {
                        try {
                            scope.assertCurrent();
                            return true;
                        } catch {
                            return false;
                        }
                    },
                }
            );
        }
        scope.assertCurrent();
        await this.refresh();
        scope.assertCurrent();
        await this.publish(
            {
                userId: scope.uid,
                sessionId: payload.sessionId,
                kind: 'edit',
                operationId: payload.operationId,
                source: 'saved_editor',
                replayed: true,
            },
            { invalidationVerified: true }
        );
        return result;
    }
    async reviewConflict(sessionId, { operationId = null } = {}) {
        const scope = this.scope();
        if (!this.queue.checkOnline()) throw new Error('Connect to review a conflict safely');
        await this.refresh();
        const entries = this.entries(scope.uid, sessionId);
        let drafts = entries;
        if (operationId) {
            drafts = [];
            const visited = new Set();
            let entry = entries.find(item => item.descriptor.payload.operationId === operationId);
            if (!entry) throw new Error('Selected draft no longer belongs to this pending session');
            while (entry && !visited.has(entry.id)) {
                visited.add(entry.id);
                drafts.push(entry);
                entry = entries.find(
                    item => item.descriptor.payload.operationId === entry.descriptor.payload.predecessorOperationId
                );
            }
        }
        // Fence each immutable old ID before a replacement can be submitted.
        // A possibly sent payload is never modified or discarded on assumption.
        for (const entry of drafts) {
            const invocation = {};
            await this.cache.withSessionMutation(
                scope.uid,
                () => this.repository.commit(scope, entry.descriptor.payload, { fenceOnly: true, invocation }),
                { sessionId, kind: 'edit', operationId: entry.descriptor.payload.operationId },
                { isNoCommitError: error => hasSavedEditNoCommitProof(error, scope.uid, invocation) }
            );
            scope.assertCurrent();
        }
        const current = await this.repository.read(scope, sessionId);
        scope.assertCurrent();
        return { baseline: current, deleted: !current, supersede: drafts.map(entry => entry.id) };
    }
    async discardPending(sessionId) {
        const scope = this.scope();
        const result = await this.reviewConflict(sessionId);
        scope.assertCurrent();
        for (const id of result.supersede) {
            scope.assertCurrent();
            await this.queue.acknowledgeOperation(id);
        }
        scope.assertCurrent();
        await this.refresh();
        await this.publish(
            { userId: scope.uid, sessionId, kind: 'edit', source: 'saved_editor', discarded: true },
            { invalidationVerified: true }
        );
    }
}
