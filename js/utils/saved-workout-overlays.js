import { fromDbToSessionModel } from './firestore-serialization.js';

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
export function savedWorkoutDisplay(document, pending = false, conflict = false) {
    const projected = Object.fromEntries(
        Object.entries(document.fields).map(([key, value]) => [key, displayValue(value)])
    );
    const normalized = fromDbToSessionModel(projected);
    return {
        ...projected,
        ...normalized,
        // Canonical fields keep legacy name/type/load aliases usable by every
        // visual consumer. Preserve extra display fields without ever using
        // this numeric projection as the raw source of a write or draft copy.
        ejercicios: normalized.ejercicios.map((exercise, index) => ({
            ...projected.ejercicios[index],
            ...exercise,
            sets: exercise.sets.map((set, setIndex) => ({
                ...projected.ejercicios[index]?.sets?.[setIndex],
                ...set,
            })),
        })),
        id: document.name.split('/').at(-1),
        pendingEdit: pending,
        editConflict: conflict,
    };
}
export function applySavedWorkoutOverlays(sessions, userId) {
    return sessions.map(session => {
        const overlay = getSavedWorkoutOverlay(userId, session.id || session.sessionId);
        return overlay ? { ...session, ...savedWorkoutDisplay(overlay.document, true, overlay.conflict) } : session;
    });
}
