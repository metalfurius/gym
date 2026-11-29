import fs from 'node:fs';
import { fileURLToPath } from 'node:url';
import { afterAll, beforeAll, beforeEach, describe, expect, it, jest } from '@jest/globals';
import { savedWorkoutDocument } from '../fixtures/saved-workout-fixture.js';
import { createEditPayload, encodeEditDocument, projectEdit } from '../../js/utils/saved-workout-wire.js';
import {
    applySavedWorkoutOverlays,
    clearSavedWorkoutOverlays,
    savedWorkoutDisplay,
    setSavedWorkoutOverlays,
} from '../../js/utils/saved-workout-overlays.js';
import { fromDbToSessionModel, serializeSessionsForCache } from '../../js/utils/firestore-serialization.js';
import { beginAccountSession } from '../../js/utils/account-scope.js';
import { setCurrentUser } from '../../js/utils/auth-state.js';
import { localFirstCache } from '../../js/utils/local-first-cache.js';
import { ExerciseCacheManager } from '../../js/exercise-cache.js';
import { setLanguage } from '../../js/i18n.js';

const uid = 'legacy-owner';
const html = fs.readFileSync(fileURLToPath(new URL('../../index.html', import.meta.url)), 'utf8');
let ui;
let progress;
const timestamp = () => new Date(Date.now() - 60 * 60 * 1000);
const ex = raw => raw.fields.ejercicios.arrayValue.values[0].mapValue.fields;
const set = raw => ex(raw).sets.arrayValue.values[0].mapValue.fields;
function legacyRaw() {
    const raw = savedWorkoutDocument(uid);
    raw.fields.fecha.timestampValue = timestamp().toISOString();
    const exercise = ex(raw);
    exercise.name = exercise.nombreEjercicio;
    delete exercise.nombreEjercicio;
    exercise.type = exercise.tipoEjercicio;
    delete exercise.tipoEjercicio;
    exercise.load_type = { stringValue: ' BODYWEIGHT ' };
    delete exercise.tipoCarga;
    set(raw).totalWeight = { doubleValue: 77.5 };
    return raw;
}
function normalizedHistory({ invalidBodyweight = false } = {}) {
    return Array.from({ length: 3 }, (_, index) => ({
        id: `s${index + 1}`,
        ...fromDbToSessionModel({
            nombreEntrenamiento: `Original ${index + 1}`,
            pesoUsuario: invalidBodyweight ? 'malformed legacy weight' : 72.5,
            fecha: { toDate: () => new Date(timestamp().getTime() - index * 86_400_000) },
            ejercicios: [
                {
                    name: 'Pull up',
                    type: 'strength',
                    load_type: ' BODYWEIGHT ',
                    executionMode: 'two_hand',
                    targetDuration: '3 min goal',
                    sets: [{ weight: 5, repeticiones: 8, totalWeight: 77.5, restTime: '01:30' }],
                },
            ],
        }),
    }));
}
async function showProgress(sessions) {
    await localFirstCache.set(`progress:sessions:${uid}`, serializeSessionsForCache(sessions), {
        metadata: { complete: true, ownerId: uid },
    });
    await progress.loadExerciseList();
    const select = document.getElementById('exercise-select');
    const option = [...select.options].find(item => item.value.includes('Pull'));
    expect(option).toBeTruthy();
    expect(option.textContent).toContain('3');
    select.value = option.value;
    document.getElementById('metric-select').value = 'weight';
    await progress.updateChart();
    return document.querySelector('#progress-data-table tbody tr:last-child td:last-child')?.textContent;
}

beforeAll(async () => {
    document.open();
    document.write(html);
    document.close();
    globalThis.Chart = class {
        destroy() {}
    };
    jest.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({});
    ui = await import('../../js/ui.js');
    progress = await import('../../js/progress.js');
});
beforeEach(() => {
    setLanguage('en', { persist: false, apply: true });
    setCurrentUser({ uid });
    beginAccountSession(uid);
    clearSavedWorkoutOverlays();
    progress.resetProgressView();
    localFirstCache.memoryCache.clear();
    localFirstCache.indexedDbEnabled = false;
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: false });
});
afterAll(() => {
    clearSavedWorkoutOverlays();
    setCurrentUser(null);
    beginAccountSession(null);
    jest.restoreAllMocks();
});

describe('real visual consumers of legacy saved-edit overlays', () => {
    it('keeps canonical strength identity and metrics during a note-only edit without rewriting raw aliases', async () => {
        const raw = legacyRaw();
        const before = JSON.stringify(encodeEditDocument(raw));
        const payload = createEditPayload(raw, {
            userId: uid,
            sessionId: 's1',
            operationId: 'edit-legacy-note-only-operation',
            changes: [{ field: 'notes', value: 'Only the session note changed' }],
        });
        const edited = projectEdit(payload);
        setSavedWorkoutOverlays(uid, new Map([['s1', { document: edited, conflict: false }]]));
        const history = normalizedHistory();
        const overlay = applySavedWorkoutOverlays(history, uid);
        expect(overlay).toHaveLength(3);
        expect(overlay[0].id).toBe('s1');
        expect(overlay[0].ejercicios[0]).toMatchObject({
            nombreEjercicio: 'Pull up',
            tipoEjercicio: 'strength',
            tipoCarga: 'bodyweight',
            name: 'Pull up',
            type: 'strength',
            modoEjecucion: 'two_hand',
        });
        expect(overlay[0].ejercicios[0].sets[0]).toMatchObject({ peso: 5, reps: 8, pesoTotal: 77.5 });
        expect(overlay[0].ejercicios[0].unknown).toBeDefined();
        ui.showSessionDetail(overlay[0]);
        expect(document.getElementById('session-detail-exercises').textContent).toContain('Pull up');
        expect(document.querySelectorAll('#session-detail-exercises .sets-list li')).toHaveLength(1);
        expect(await showProgress(history)).toBe('77.5');
        const cache = new ExerciseCacheManager();
        cache.setUser(uid);
        const suggestion = cache.getExerciseSuggestions('Pull up', 'two_hand', 'bodyweight');
        expect(suggestion).toMatchObject({ hasHistory: true, pendingEdit: true, suggestions: { peso: 5, reps: 8 } });
        expect(JSON.stringify(encodeEditDocument(raw))).toBe(before);
        expect(edited.fields.unknown).toEqual(raw.fields.unknown);
        expect(Object.is(edited.fields.unknown.mapValue.fields.negativeZero.doubleValue, -0)).toBe(true);
        expect(ex(edited)).not.toHaveProperty('nombreEjercicio');
        expect(ex(edited)).not.toHaveProperty('tipoEjercicio');
        expect(ex(edited).load_type).toEqual(ex(raw).load_type);
    });

    it.each([true, false])(
        'shows fresh signed loads and no stale derived fallback (saved bodyweight valid=%s)',
        async valid => {
            const raw = legacyRaw();
            if (!valid) raw.fields.pesoUsuario = { stringValue: 'malformed legacy weight' };
            set(raw).total_load = { doubleValue: 77.5 };
            const payload = createEditPayload(raw, {
                userId: uid,
                sessionId: 's1',
                operationId: `edit-legacy-total-${valid}-operation`,
                changes: [{ field: 'weight', exerciseIndex: 0, setIndex: 0, value: '-2,5' }],
            });
            const edited = projectEdit(payload);
            setSavedWorkoutOverlays(uid, new Map([['s1', { document: edited, conflict: false }]]));
            const history = normalizedHistory({ invalidBodyweight: !valid });
            const overlay = applySavedWorkoutOverlays(history, uid)[0];
            ui.showSessionDetail(overlay);
            const text = document.getElementById('session-detail-exercises').textContent;
            expect(text).toContain('-2.5');
            expect(text).not.toContain('77.5');
            expect(await showProgress(history)).toBe(valid ? '70' : '-2.5');
            const cache = new ExerciseCacheManager();
            cache.setUser(uid);
            const last = cache.getExerciseSuggestions('Pull up', 'two_hand', 'bodyweight').suggestions.lastSets[0];
            expect(last.peso).toBe(-2.5);
            if (valid) expect(last.pesoTotal).toBe(70);
            else expect(last).not.toHaveProperty('pesoTotal');
            for (const key of ['pesoTotal', 'totalWeight', 'total_load']) {
                if (valid) expect(set(edited)[key]).toEqual({ doubleValue: 70 });
                else expect(set(edited)).not.toHaveProperty(key);
            }
            expect(set(edited).unknown).toEqual(set(raw).unknown);
            expect(savedWorkoutDisplay(edited).ejercicios[0].tipoCarga).toBe('bodyweight');
        }
    );
});
