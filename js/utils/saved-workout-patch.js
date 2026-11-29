import { parseDecimalInput, parseIntegerInput } from './numeric-input.js';
import { computeBodyweightTotalLoad } from './bodyweight.js';
import { resolveExerciseLoadType } from './load-type.js';

// This module operates on Firestore REST Documents, before SDK projection can
// round int64 values or discard unknown fields. It does not perform a write.
export class WorkoutPatchError extends Error {
    constructor(code, index = null) {
        super(code);
        this.name = 'WorkoutPatchError';
        this.code = code;
        this.index = index;
    }
}

const own = (value, key) => Object.prototype.hasOwnProperty.call(value, key);
const fail = (code, index) => {
    throw new WorkoutPatchError(code, index);
};

function copy(value) {
    if (Array.isArray(value)) return value.map(copy);
    if (value && typeof value === 'object') {
        const result = {};
        for (const key of Object.keys(value)) {
            // Define instead of assignment: raw maps may legally contain
            // __proto__, constructor, or other names inherited by JS objects.
            Object.defineProperty(result, key, {
                value: copy(value[key]),
                enumerable: true,
                writable: true,
                configurable: true,
            });
        }
        return result;
    }
    return value;
}

function equal(a, b) {
    if (Object.is(a, b)) return true;
    if (!a || !b || typeof a !== 'object' || typeof b !== 'object' || Array.isArray(a) !== Array.isArray(b))
    {return false;}
    const keys = Object.keys(a);
    return keys.length === Object.keys(b).length && keys.every(key => own(b, key) && equal(a[key], b[key]));
}

export function assertWorkoutDocument(document, ownerId, sessionId) {
    if (
        typeof ownerId !== 'string' ||
        !ownerId ||
        ownerId.includes('/') ||
        typeof sessionId !== 'string' ||
        !sessionId ||
        sessionId.includes('/')
    )
    {fail('identity');}
    const suffix = `/documents/users/${ownerId}/sesiones_entrenamiento/${sessionId}`;
    // Firestore's resource name contains the literal document ID. Percent
    // sequences are not URL-decoded into a different identity.
    if (
        typeof document?.name !== 'string' ||
        !document.name.endsWith(suffix) ||
        !/^projects\/[^/]+\/databases\/[^/]+$/.test(document.name.slice(0, -suffix.length)) ||
        !document.fields ||
        Array.isArray(document.fields) ||
        typeof document.fields !== 'object' ||
        typeof document.updateTime !== 'string' ||
        !document.updateTime
    )
    {fail('document');}
}

function mapAt(values, index) {
    if (!Number.isSafeInteger(index) || index < 0 || !Array.isArray(values) || index >= values.length) fail('path');
    const fields = values[index]?.mapValue?.fields;
    if (!fields || typeof fields !== 'object' || Array.isArray(fields)) fail('path');
    return fields;
}

function scalar(value) {
    if (!value || typeof value !== 'object') return null;
    for (const type of ['integerValue', 'doubleValue', 'stringValue']) if (own(value, type)) return value[type];
    return null;
}

function numberValue(value, integer = false) {
    return integer ? { integerValue: String(value) } : { doubleValue: value };
}

function text(value, max, required = false) {
    if (typeof value !== 'string' || value.length > max || (required && !value.trim())) fail('text');
    // Preserve intentional whitespace rather than silently editing it.
    return { stringValue: value };
}

function numeric(value, { integer = false, min = 0, max }) {
    const parse = integer ? parseIntegerInput : parseDecimalInput;
    const parsed = parse(value, { allowEmpty: false, allowSign: min < 0, min, max, roundTo: integer ? null : 1 });
    if (!parsed.isValid) fail(`number.${parsed.errorCode}`);
    return numberValue(parsed.value, integer);
}

function assignAliases(fields, canonical, aliases, value) {
    fields[canonical] = copy(value);
    for (const alias of aliases) if (own(fields, alias)) fields[alias] = copy(value);
}

function savedLoadType(exercise) {
    // Use the same alias precedence and case/whitespace rules as capture and
    // display. Convert explicit REST nulls, while keeping malformed non-null
    // values non-null so they cannot accidentally enable a fallback alias.
    return resolveExerciseLoadType(
        Object.fromEntries(
            ['tipoCarga', 'loadType', 'load_type', 'tipo_carga']
                .filter(key => own(exercise, key))
                .map(key => {
                    const value = exercise[key];
                    return [key, value?.stringValue ?? (own(value || {}, 'nullValue') ? null : value)];
                })
        )
    );
}

function savedBodyweight(fields) {
    const value = fields.pesoUsuario;
    return scalar(value === undefined || own(value || {}, 'nullValue') ? fields.userWeight : value);
}

function applyChange(fields, change) {
    if (
        !change ||
        typeof change !== 'object' ||
        Array.isArray(change) ||
        Object.keys(change).some(key => !['field', 'exerciseIndex', 'setIndex', 'value'].includes(key))
    )
    {fail('path');}
    if (change.field === 'label' || change.field === 'notes') {
        if (own(change, 'exerciseIndex') || own(change, 'setIndex')) fail('path');
        if (change.field === 'label') fields.nombreEntrenamiento = text(change.value, 200, true);
        else fields.notas = text(change.value, 10000);
        return;
    }
    const exercise = mapAt(fields.ejercicios?.arrayValue?.values, change.exerciseIndex);
    if (['exerciseNotes', 'recordedDurationSeconds'].includes(change.field)) {
        if (own(change, 'setIndex')) fail('path');
        if (change.field === 'exerciseNotes') exercise.notasEjercicio = text(change.value, 10000);
        // Explicitly a measurement in seconds; objetivoDuracion, duracion,
        // duration and tiempoDescanso retain their original, ambiguous meaning.
        else exercise.duracionRegistradaSegundos = numeric(change.value, { integer: true, max: 604800 });
        return;
    }
    if (!['weight', 'reps'].includes(change.field)) fail('path');
    const set = mapAt(exercise.sets?.arrayValue?.values, change.setIndex);
    if (change.field === 'reps') {
        assignAliases(set, 'reps', ['repeticiones'], numeric(change.value, { integer: true, max: 1000 }));
        return;
    }
    const bodyweight = savedLoadType(exercise) === 'bodyweight';
    const value = numeric(change.value, { min: bodyweight ? -500 : 0, max: 500 });
    assignAliases(set, 'peso', ['weight'], value);
    if (bodyweight) {
        const total = computeBodyweightTotalLoad(value.doubleValue, savedBodyweight(fields));
        // A historical derived total cannot stay stale. If the saved bodyweight
        // cannot establish a new total, remove every known fallback too.
        if (total === null) {
            for (const key of ['pesoTotal', 'totalWeight', 'total_load']) delete set[key];
        } else assignAliases(set, 'pesoTotal', ['totalWeight', 'total_load'], numberValue(total));
    }
}

export function prepareWorkoutPatch(document, { ownerId, sessionId, operationId, changes } = {}) {
    assertWorkoutDocument(document, ownerId, sessionId);
    if (typeof operationId !== 'string' || !/^[a-zA-Z0-9_-]{20,128}$/.test(operationId)) fail('operation');
    if (!Array.isArray(changes) || !changes.length || changes.length > 500) fail('changes');
    const fields = copy(document.fields);
    const paths = new Set();
    changes.forEach((change, index) => {
        try {
            const path = JSON.stringify([change?.field, change?.exerciseIndex ?? null, change?.setIndex ?? null]);
            if (paths.has(path)) fail('duplicate');
            paths.add(path);
            applyChange(fields, change);
        } catch (error) {
            if (error instanceof WorkoutPatchError) error.index = index;
            throw error;
        }
    });
    if (equal(fields, document.fields)) fail('unchanged');
    return {
        version: 1,
        ownerId,
        sessionId,
        operationId,
        baseline: copy(document),
        changes: copy(changes),
    };
}

export function applyWorkoutPatch(current, intent, ownerId) {
    if (!intent || intent.version !== 1 || intent.ownerId !== ownerId) fail('owner');
    assertWorkoutDocument(intent.baseline, ownerId, intent.sessionId);
    if (!current) return { status: 'deleted' };
    assertWorkoutDocument(current, ownerId, intent.sessionId);
    if (
        current.name !== intent.baseline.name ||
        current.updateTime !== intent.baseline.updateTime ||
        !equal(current.fields, intent.baseline.fields)
    )
    {return { status: 'conflict', current: copy(current) };}
    // Revalidate durable input rather than trusting a queue envelope or UI.
    prepareWorkoutPatch(intent.baseline, intent);
    const fields = copy(current.fields);
    intent.changes.forEach(change => applyChange(fields, change));
    const fieldPaths = [
        ...new Set(
            intent.changes.map(change =>
                ['weight', 'reps', 'exerciseNotes', 'recordedDurationSeconds'].includes(change.field)
                    ? 'ejercicios'
                    : change.field === 'label'
                        ? 'nombreEntrenamiento'
                        : 'notas'
            )
        ),
    ];
    // Arrays must be replaced as one raw value. The backend transaction must
    // still check this updateTime, update the revision, and create its receipt.
    return { status: 'ready', document: { ...copy(current), fields }, fieldPaths, updateTime: current.updateTime };
}
