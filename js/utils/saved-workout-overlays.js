import { resolveExerciseExecutionMode } from './execution-mode.js';
import { resolveExerciseLoadType } from './load-type.js';

const owners = new Map();
export function setSavedWorkoutOverlays(userId, overlays) {
    owners.set(userId, overlays);
}
export function clearSavedWorkoutOverlays() {
    owners.clear();
}
export function getSavedWorkoutOverlay(userId, sessionId) {
    return owners.get(userId)?.get(sessionId) || null;
}
export function getSavedWorkoutOverlays(userId) {
    return owners.get(userId) || new Map();
}
export function hasSavedWorkoutEdits(userId) {
    return getSavedWorkoutOverlays(userId).size > 0;
}
function displayValue(value) {
    if ('timestampValue' in value) {
        const iso = value.timestampValue;
        return { toDate: () => new Date(iso), toMillis: () => Date.parse(iso) };
    }
    if ('mapValue' in value) {
        return Object.fromEntries(
            Object.entries(value.mapValue.fields || {}).map(([key, item]) => [key, displayValue(item)])
        );
    }
    if ('arrayValue' in value) return (value.arrayValue.values || []).map(displayValue);
    if ('integerValue' in value) return Number(value.integerValue);
    if ('doubleValue' in value) return Number(value.doubleValue);
    return value.stringValue ?? value.booleanValue ?? null;
}
// Resolve display aliases without coercing recorded values, deriving totals or
// mutating the SDK/cache object. Raw REST documents remain the write authority.
function isRecord(value) {
    return value !== null && typeof value === 'object' && !Array.isArray(value);
}
function copyAliases(source, aliases) {
    const projected = { ...source };
    for (const [canonical, alternatives] of Object.entries(aliases)) {
        const value = [canonical, ...alternatives].map(key => source[key])
            .find(item => item !== undefined && item !== null);
        if (value !== undefined) projected[canonical] = value;
    }
    return projected;
}
export function projectSavedWorkoutAliases(session) {
    const projected = copyAliases(session, {
        routineId: ['rutinaId'], pesoUsuario: ['userWeight'],
        nombreEntrenamiento: ['diaEntrenamiento', 'dia'],
    });
    if (!Array.isArray(session.ejercicios)) return projected;
    projected.ejercicios = session.ejercicios.filter(isRecord).map(exercise => {
        const value = copyAliases(exercise, {
            objetivoSets: ['targetSets'], objetivoReps: ['targetReps'], objetivoDuracion: ['targetDuration'],
            notasEjercicio: ['notes'],
        });
        value.nombreEjercicio = exercise.nombreEjercicio || exercise.name || exercise.ejercicio || '';
        value.tipoEjercicio = exercise.tipoEjercicio || exercise.type || exercise.tipo || 'strength';
        if (value.tipoEjercicio === 'strength') {
            value.modoEjecucion = resolveExerciseExecutionMode(exercise);
            value.tipoCarga = resolveExerciseLoadType(exercise);
        }
        value.sets = (Array.isArray(exercise.sets) ? exercise.sets : []).filter(isRecord).map(set => copyAliases(set, {
            peso: ['weight'], reps: ['repeticiones'], pesoTotal: ['totalWeight', 'total_load'],
            tiempoDescanso: ['restTime'],
        }));
        return value;
    });
    return projected;
}
export function savedWorkoutDisplay(document, pending = false, conflict = false) {
    const projected = Object.fromEntries(
        Object.entries(document.fields).map(([key, value]) => [key, displayValue(value)])
    );
    return {
        ...projectSavedWorkoutAliases(projected),
        id: document.name.split('/').at(-1),
        pendingEdit: pending,
        editConflict: conflict,
    };
}
export function applySavedWorkoutOverlays(sessions, userId) {
    return sessions.map(session => {
        const overlay = getSavedWorkoutOverlay(userId, session.id || session.sessionId);
        return overlay ? { ...session, ...savedWorkoutDisplay(overlay.document, true, overlay.conflict) } : projectSavedWorkoutAliases(session);
    });
}
