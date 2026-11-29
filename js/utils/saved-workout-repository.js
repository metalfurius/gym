import { applyWorkoutPatch } from './saved-workout-patch.js';
import { encodeBackupFields, validateBackupTimestamp } from './backup-codec.js';
import {
    EDIT_PROTOCOL,
    canonical,
    decodeEditPayload,
    editHash,
    normalizeEditDocument,
    isEditReceiptData,
    createEditPayload,
} from './saved-workout-wire.js';

const noCommitProofs = new WeakMap();
export function hasSavedEditNoCommitProof(error, userId, invocation) {
    const proof = error && noCommitProofs.get(error);
    return !!proof && proof.userId === userId && proof.invocation === invocation;
}
const rejectedCommitStatuses = new Map([
    [400, new Set(['INVALID_ARGUMENT', 'FAILED_PRECONDITION', 'OUT_OF_RANGE'])],
    [401, new Set(['UNAUTHENTICATED'])],
    [403, new Set(['PERMISSION_DENIED'])],
    [404, new Set(['NOT_FOUND'])],
    [409, new Set(['ABORTED', 'ALREADY_EXISTS', 'FAILED_PRECONDITION'])],
    [412, new Set(['FAILED_PRECONDITION'])],
]);

export class SavedEditConflict extends Error {
    constructor(status, current = null) {
        super(status);
        this.code = 'sync/conflict';
        this.result = { status, current };
        this.name = 'SavedEditConflict';
    }
}
const str = stringValue => ({ stringValue });
const int = integerValue => ({ integerValue: String(integerValue) });
const same = (a, b) => JSON.stringify(canonical(a)) === JSON.stringify(canonical(b));
async function abortable(promise, signal) {
    signal.throwIfAborted();
    let abort;
    const cancelled = new Promise((resolve, reject) => {
        abort = () => reject(signal.reason);
        signal.addEventListener('abort', abort, { once: true });
    });
    try {
        return await Promise.race([promise, cancelled]);
    } finally {
        signal.removeEventListener('abort', abort);
    }
}
const revision = document => {
    const value = document?.fields?.revision?.integerValue;
    if (typeof value !== 'string' || !/^\d+$/.test(value) || BigInt(value) >= 2n ** 63n - 1n) {
        throw new Error('Invalid session counter');
    }
    return BigInt(value);
};

export function createSavedWorkoutRepository({
    projectId,
    fetchImpl = globalThis.fetch,
    trackRead = () => {},
    trackWrite = () => {},
    requestTimeoutMs = 20_000,
}) {
    if (typeof projectId !== 'string' || !/^[a-z0-9][a-z0-9-]{0,62}$/.test(projectId)) {
        throw new Error('Invalid saved-edit project');
    }
    const database = `projects/${projectId}/databases/(default)`;
    const root = `${database}/documents`;
    const documentName = (scope, tail) => `${root}/users/${encodeId(scope.uid)}/${tail}`;
    const httpUrl = name =>
        `https://firestore.googleapis.com/v1/${name
            .split('/')
            .map(encodeURIComponent)
            .join('/')
            .replace(/documents%3Acommit$/, 'documents:commit')}`;
    async function request(scope, name, { signal, body, commitState } = {}) {
        scope.assertCurrent();
        signal?.throwIfAborted();
        const controller = new AbortController();
        const abort = () => controller.abort(signal.reason);
        signal?.addEventListener('abort', abort, { once: true });
        const timeout = setTimeout(
            () => controller.abort(new Error('Saved edit request timed out; operation retained')),
            requestTimeoutMs
        );
        try {
            const token = await abortable(scope.getIdToken(), controller.signal);
            scope.assertCurrent();
            signal?.throwIfAborted();
            controller.signal.throwIfAborted();
            // A dispatched Commit may have succeeded even if its response is
            // lost, malformed, aborted or followed by an owner change. Only a
            // validated atomic rejection can restore the previous state.
            const previouslyUncertain = commitState?.mayHaveCommitted;
            if (body && commitState) commitState.mayHaveCommitted = true;
            const response = await abortable(
                fetchImpl(httpUrl(name), {
                    method: body ? 'POST' : 'GET',
                    signal: controller.signal,
                    cache: 'no-store',
                    credentials: 'omit',
                    redirect: 'error',
                    headers: {
                        Authorization: `Bearer ${token}`,
                        ...(body ? { 'Content-Type': 'application/json' } : {}),
                    },
                    ...(body ? { body: JSON.stringify(body) } : {}),
                }),
                controller.signal
            );
            scope.assertCurrent();
            signal?.throwIfAborted();
            if (!body && response.status === 404) {
                trackRead(1, 'savedEdit.raw');
                return null;
            }
            if (!response.ok) {
                const error = new Error(`Saved edit request failed (HTTP ${response.status})`);
                error.status = response.status;
                try {
                    const rejection = (await abortable(response.json(), controller.signal))?.error;
                    error.rpcStatus = rejection?.status;
                    if (body && commitState && rejection?.code === response.status
                        && rejectedCommitStatuses.get(response.status)?.has(rejection.status)) {
                        commitState.mayHaveCommitted = previouslyUncertain;
                    }
                } catch {
                    /* Status still fails closed. */
                }
                throw error;
            }
            const value = await abortable(response.json(), controller.signal);
            scope.assertCurrent();
            signal?.throwIfAborted();
            if (!value || typeof value !== 'object' || value.error) throw new Error('Invalid saved edit response');
            if (!body) {
                trackRead(1, 'savedEdit.raw');
                if (value.name !== name) throw new Error('Saved edit response belongs to a different document');
                return normalizeEditDocument({ ...value, fields: value.fields || {} });
            }
            if (!Array.isArray(value.writeResults) || value.writeResults.length !== body.writes.length) {
                throw new Error('Invalid saved edit commit acknowledgement; retained for receipt recovery');
            }
            validateBackupTimestamp(value.commitTime);
            for (const result of value.writeResults) validateBackupTimestamp(result.updateTime);
            trackWrite(body.writes.length, 'savedEdit.commit');
            return value;
        } finally {
            clearTimeout(timeout);
            signal?.removeEventListener('abort', abort);
        }
    }
    const get = (scope, tail, options) => request(scope, documentName(scope, tail), options);
    async function checkProtocol(scope, options) {
        const [global, policy, syncGlobal] = await Promise.all([
            request(scope, `${root}/runtime_config/saved_edit_protocol`, options),
            get(scope, 'app_data/sync_protocol', options),
            request(scope, `${root}/runtime_config/sync_protocol`, options),
        ]);
        if (
            global?.fields.version?.integerValue !== String(EDIT_PROTOCOL.version) ||
            global?.fields.epoch?.stringValue !== EDIT_PROTOCOL.epoch ||
            policy?.fields.version?.integerValue !== '1' ||
            syncGlobal?.fields.version?.integerValue !== '1' ||
            !syncGlobal?.fields.epoch?.stringValue ||
            policy?.fields.epoch?.stringValue !== syncGlobal.fields.epoch.stringValue
        ) {
            throw new Error('Saved editing requires the verified server protocol');
        }
    }
    function validReceipt(receipt, payload, fingerprint = null) {
        const fields = receipt?.fields;
        const data =
            fields &&
            Object.fromEntries(
                Object.entries(fields).map(([key, value]) => [
                    key,
                    key === 'proof'
                        ? (value.arrayValue?.values || []).map(item => ({
                            index: Number(item.mapValue?.fields?.index?.integerValue),
                            sets: (item.mapValue?.fields?.sets?.arrayValue?.values || []).map(item =>
                                Number(item.integerValue)
                            ),
                        }))
                        : (value.stringValue ?? value.integerValue ?? null),
                ])
            );
        return (
            isEditReceiptData(data, payload.sessionId, payload.operationId) &&
            (!fingerprint || fields.intentHash.stringValue === fingerprint)
        );
    }
    async function commitEdit(scope, payload, options) {
        if (payload.userId !== scope.uid) throw new Error('Saved edit belongs to a different owner');
        const intent = decodeEditPayload(payload);
        // Snapshot the validated wire before any await. Another local
        // consumer cannot change an in-flight operation under its old ID.
        payload = createEditPayload(intent.baseline, { ...payload, changes: intent.changes });
        const intentHash = await editHash(payload);
        await checkProtocol(scope, options);
        for (let attempt = 0; attempt < 4; attempt++) {
            scope.assertCurrent();
            const receipt = await get(scope, `session_edits/${encodeId(payload.operationId)}`, options);
            if (receipt) {
                if (!validReceipt(receipt, payload, intentHash)) {
                    throw new Error('Edit operation ID was reused for different data');
                }
                const current = await get(scope, `sesiones_entrenamiento/${encodeId(payload.sessionId)}`, options);
                return {
                    status: receipt.fields.status.stringValue,
                    replayed: true,
                    receipt,
                    current,
                    document: current,
                };
            }
            const [current, counter, head] = await Promise.all([
                get(scope, `sesiones_entrenamiento/${encodeId(payload.sessionId)}`, options),
                get(scope, 'app_data/session_revision', options),
                get(scope, `session_edit_heads/${encodeId(payload.sessionId)}`, options),
            ]);
            const reject = async status => {
                const rejectedFields = {
                    sessionId: str(payload.sessionId),
                    operationId: str(payload.operationId),
                    kind: str('edit'),
                    intentHash: str(intentHash),
                    status: str(status),
                    revision: int(revision(counter)),
                    baseUpdateTime: str(payload.baseline.updateTime),
                    afterHash: { nullValue: null },
                    predecessorOperationId: payload.predecessorOperationId
                        ? str(payload.predecessorOperationId)
                        : { nullValue: null },
                    proof: { arrayValue: { values: [] } },
                };
                await request(scope, `${database}/documents:commit`, {
                    ...options,
                    body: {
                        writes: [
                            {
                                update: {
                                    name: documentName(scope, `session_edits/${payload.operationId}`),
                                    fields: rejectedFields,
                                },
                                currentDocument: { exists: false },
                            },
                        ],
                    },
                });
                return { status, current, receipt: { fields: rejectedFields } };
            };
            if (!current) return reject('deleted');
            if (options.fenceOnly) return reject('conflict');
            let effective = intent;
            if (payload.predecessorOperationId) {
                const predecessor = await get(
                    scope,
                    `session_edits/${encodeId(payload.predecessorOperationId)}`,
                    options
                );
                if (!predecessor) {
                    const error = new Error('Previous edit is not acknowledged yet');
                    error.code = 'saved-edit/waiting';
                    throw error;
                }
                if (
                    !validReceipt(predecessor, {
                        sessionId: payload.sessionId,
                        operationId: payload.predecessorOperationId,
                    }) ||
                    head?.fields.lastOperationId?.stringValue !== payload.predecessorOperationId ||
                    predecessor.fields.status?.stringValue !== 'applied' ||
                    predecessor.fields.afterHash?.stringValue !==
                        (await editHash(encodeBackupFields(current.fields))) ||
                    !same(encodeBackupFields(current.fields), payload.baseline.fields)
                ) {
                    return reject('conflict');
                }
                effective = { ...intent, baseline: { ...intent.baseline, updateTime: current.updateTime } };
            }
            const patched = applyWorkoutPatch(current, effective, scope.uid);
            if (patched.status !== 'ready') return reject(patched.status);
            const next = revision(counter) + 1n;
            const afterHash = await editHash(encodeBackupFields(patched.document.fields));
            const receiptFields = {
                sessionId: str(payload.sessionId),
                operationId: str(payload.operationId),
                kind: str('edit'),
                status: str('applied'),
                intentHash: str(intentHash),
                afterHash: str(afterHash),
                revision: int(next),
                baseUpdateTime: str(current.updateTime),
                predecessorOperationId: payload.predecessorOperationId
                    ? str(payload.predecessorOperationId)
                    : { nullValue: null },
                proof: {
                    arrayValue: {
                        values: payload.proof.map(item => ({
                            mapValue: {
                                fields: {
                                    index: int(item.index),
                                    sets: { arrayValue: { values: item.sets.map(int) } },
                                },
                            },
                        })),
                    },
                },
            };
            const writes = [
                {
                    update: { name: current.name, fields: encodeBackupFields(patched.document.fields) },
                    updateMask: { fieldPaths: patched.fieldPaths },
                    currentDocument: { updateTime: current.updateTime },
                },
                {
                    update: {
                        name: counter.name,
                        fields: { revision: int(next), lastSessionId: str(payload.sessionId) },
                    },
                    currentDocument: { updateTime: counter.updateTime },
                },
                {
                    update: {
                        name: documentName(scope, `session_edit_heads/${payload.sessionId}`),
                        fields: {
                            sessionId: str(payload.sessionId),
                            lastOperationId: str(payload.operationId),
                            revision: int(next),
                        },
                    },
                    currentDocument: head ? { updateTime: head.updateTime } : { exists: false },
                },
                {
                    update: {
                        name: documentName(scope, `session_edits/${payload.operationId}`),
                        fields: receiptFields,
                    },
                    currentDocument: { exists: false },
                },
            ];
            scope.assertCurrent();
            try {
                const result = await request(scope, `${database}/documents:commit`, {
                    ...options,
                    body: { writes },
                });
                const updateTime = result.writeResults?.[0]?.updateTime;
                return {
                    status: 'applied',
                    replayed: false,
                    receipt: { fields: receiptFields },
                    updateTime,
                    document: updateTime ? { ...patched.document, updateTime } : null,
                };
            } catch (error) {
                if (
                    ![409, 412].includes(error.status) &&
                    !['ABORTED', 'FAILED_PRECONDITION', 'ALREADY_EXISTS'].includes(error.rpcStatus)
                ) {
                    if (error.status !== 403) throw error;
                    const [proofReceipt, proofCounter, proofSession] = await Promise.all([
                        get(scope, `session_edits/${payload.operationId}`, options),
                        get(scope, 'app_data/session_revision', options),
                        get(scope, `sesiones_entrenamiento/${payload.sessionId}`, options),
                    ]);
                    if (
                        !validReceipt(proofReceipt, payload, intentHash) &&
                        revision(proofCounter) <= revision(counter) &&
                        proofSession?.updateTime === current.updateTime
                    ) {
                        throw error;
                    }
                    await checkProtocol(scope, options);
                }
                // Re-read receipt/session before deciding whether this was
                // acknowledgement loss, a counter race or an edit conflict.
                if (attempt === 3) {
                    const busy = new Error('Concurrent edit is busy; retained for retry');
                    busy.code = 'saved-edit/busy';
                    throw busy;
                }
            }
        }
    }
    return {
        read: (scope, sessionId, options) => get(scope, `sesiones_entrenamiento/${encodeId(sessionId)}`, options),
        readReceipt: (scope, sessionId, operationId, options) =>
            get(scope, `session_edits/${encodeId(operationId)}`, options).then(receipt =>
                validReceipt(receipt, { sessionId, operationId }) ? receipt : null
            ),
        async commit(scope, payload, options = {}) {
            const commitState = { mayHaveCommitted: false };
            try {
                return await commitEdit(scope, payload, { ...options, commitState });
            } catch (error) {
                // This is attempt-only cache cleanup evidence. The durable edit
                // intent is retained on every error and must still replay.
                if (!commitState.mayHaveCommitted && payload?.userId === scope.uid
                    && options.invocation && typeof options.invocation === 'object'
                    && error && typeof error === 'object') {
                    noCommitProofs.set(error, { userId: scope.uid, invocation: options.invocation });
                }
                throw error;
            }
        },
    };
}
function encodeId(value) {
    if (typeof value !== 'string' || !value || value.includes('/') || ['.', '..'].includes(value)) {
        throw new Error('Invalid saved edit identity');
    }
    // Resource names hold literal IDs; request() applies URL encoding once.
    return value;
}
