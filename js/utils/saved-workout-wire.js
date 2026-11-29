import { encodeBackupFields, decodeBackupFields, validateBackupTimestamp } from './backup-codec.js';
import { prepareWorkoutPatch, applyWorkoutPatch, WorkoutPatchError } from './saved-workout-patch.js';

export const EDIT_PROTOCOL = Object.freeze({ version: 1, epoch: 'gym-saved-edit-v1' });
export const EDIT_LIMIT = 500;
export function canonical(value) {
    if (Array.isArray(value)) return value.map(canonical);
    if (value && typeof value === 'object') {
        return Object.fromEntries(
            Object.keys(value)
                .sort()
                .map(key => [key, canonical(value[key])])
        );
    }
    return value;
}
export async function editHash(value) {
    const bytes = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(JSON.stringify(canonical(value))));
    return Array.from(new Uint8Array(bytes), byte => byte.toString(16).padStart(2, '0')).join('');
}
export function encodeEditDocument(document) {
    if (!document) return null;
    validateBackupTimestamp(document.updateTime);
    return {
        name: document.name,
        fields: encodeBackupFields(document.fields),
        updateTime: document.updateTime,
        ...(document.createTime ? { createTime: validateBackupTimestamp(document.createTime) } : {}),
    };
}
export function decodeEditDocument(document) {
    if (!document) return null;
    return { ...document, fields: decodeBackupFields(document.fields) };
}
export function normalizeEditDocument(document) {
    return decodeEditDocument(encodeEditDocument(document));
}

export function editProof(changes) {
    const exercises = new Map();
    for (const change of changes) {
        if (!Number.isInteger(change.exerciseIndex)) continue;
        const sets = exercises.get(change.exerciseIndex) || new Set();
        if (Number.isInteger(change.setIndex)) sets.add(change.setIndex);
        exercises.set(change.exerciseIndex, sets);
    }
    const proof = [...exercises]
        .sort(([a], [b]) => a - b)
        .map(([index, sets]) => ({ index, sets: [...sets].sort((a, b) => a - b) }));
    if (proof.length > EDIT_LIMIT || proof.reduce((count, value) => count + value.sets.length, 0) > EDIT_LIMIT) {
        throw new WorkoutPatchError('limit');
    }
    return proof;
}

export function createEditPayload(
    document,
    { userId, sessionId, operationId, changes, predecessorOperationId = null } = {}
) {
    // Input numbers also cross the durable JSON boundary. Normalize numeric
    // intent values to parser text before copying them; JSON would erase -0.
    const wireChanges = Array.isArray(changes)
        ? changes.map(change =>
            change &&
              typeof change.value === 'number' &&
              ['weight', 'reps', 'recordedDurationSeconds'].includes(change.field)
                ? {
                    ...change,
                    value: change.field === 'weight' && Object.is(change.value, -0) ? '-0' : String(change.value),
                }
                : change
        )
        : changes;
    const intent = prepareWorkoutPatch(normalizeEditDocument(document), {
        ownerId: userId,
        sessionId,
        operationId,
        changes: wireChanges,
    });
    if (
        predecessorOperationId !== null &&
        (!/^[a-zA-Z0-9_-]{20,128}$/.test(predecessorOperationId) || predecessorOperationId === operationId)
    ) {
        throw new WorkoutPatchError('operation');
    }
    return {
        version: 1,
        userId,
        sessionId,
        operationId,
        predecessorOperationId,
        baseline: encodeEditDocument(intent.baseline),
        changes: intent.changes,
        proof: editProof(intent.changes),
    };
}
export function decodeEditPayload(payload) {
    if (
        !payload ||
        Object.keys(payload).some(
            key =>
                ![
                    'version',
                    'userId',
                    'sessionId',
                    'operationId',
                    'predecessorOperationId',
                    'baseline',
                    'changes',
                    'proof',
                ].includes(key)
        ) ||
        payload.version !== 1
    ) {
        throw new WorkoutPatchError('document');
    }
    const baseline = decodeEditDocument(payload.baseline);
    const rebuilt = createEditPayload(baseline, payload);
    if (JSON.stringify(canonical(rebuilt)) !== JSON.stringify(canonical(payload))) {
        throw new WorkoutPatchError('document');
    }
    return {
        version: 1,
        ownerId: payload.userId,
        sessionId: payload.sessionId,
        operationId: payload.operationId,
        baseline,
        changes: rebuilt.changes,
    };
}
export function projectEdit(payload) {
    const intent = decodeEditPayload(payload);
    return applyWorkoutPatch(intent.baseline, intent, payload.userId).document;
}
export function editScalar(value) {
    return value?.stringValue ?? value?.integerValue ?? value?.doubleValue ?? '';
}

export function isEditReceiptData(value, sessionId, operationId) {
    return (
        !!value &&
        Object.keys(value).length === 10 &&
        value.sessionId === sessionId &&
        value.operationId === operationId &&
        /^[a-zA-Z0-9_-]{20,128}$/.test(operationId) &&
        value.kind === 'edit' &&
        ['applied', 'conflict', 'deleted'].includes(value.status) &&
        /^[a-f0-9]{64}$/.test(value.intentHash || '') &&
        (value.status === 'applied' ? /^[a-f0-9]{64}$/.test(value.afterHash || '') : value.afterHash === null) &&
        (typeof value.revision === 'string'
            ? /^\d+$/.test(value.revision)
            : Number.isInteger(value.revision) && value.revision >= 0) &&
        typeof value.baseUpdateTime === 'string' &&
        value.baseUpdateTime.length > 0 &&
        (value.predecessorOperationId === null || /^[a-zA-Z0-9_-]{20,128}$/.test(value.predecessorOperationId || '')) &&
        Array.isArray(value.proof) &&
        value.proof.length <= EDIT_LIMIT &&
        value.proof.every(
            item =>
                item &&
                Object.keys(item).length === 2 &&
                Number.isSafeInteger(item.index) &&
                item.index >= 0 &&
                Array.isArray(item.sets) &&
                item.sets.every(index => Number.isSafeInteger(index) && index >= 0)
        )
    );
}
