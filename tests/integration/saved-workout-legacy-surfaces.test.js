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
import { serializeSessionsForCache } from '../../js/utils/firestore-serialization.js';
import { beginAccountSession } from '../../js/utils/account-scope.js';
import { setCurrentUser } from '../../js/utils/auth-state.js';
import { localFirstCache } from '../../js/utils/local-first-cache.js';
import { ExerciseCacheManager } from '../../js/exercise-cache.js';
import { setLanguage } from '../../js/i18n.js';

import { savedWorkoutSdkData } from '../fixtures/saved-workout-sdk-fixture.js';
import { __firestoreState } from '../mocks/firebase-state.js';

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
function sdkHistory({ invalidBodyweight = false } = {}) {
    const fixedTime = timestamp().getTime();
    return Array.from({ length: 3 }, (_, index) => ({
        id: `s${index + 1}`,
        ...({
            nombreEntrenamiento: `Original ${index + 1}`,
            pesoUsuario: invalidBodyweight ? 'malformed legacy weight' : 72.5,
            fecha: { toDate: () => new Date(fixedTime - index * 86_400_000) },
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
        const history = sdkHistory();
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
            const history = sdkHistory({ invalidBodyweight: !valid });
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


describe('persisted legacy reads without pre-normalization', () => {
    it.each(['es', 'en'])('keeps detail, Progress and suggestions before, during and after ACK (%s)', async language => {
        setLanguage(language, { persist: false, apply: true });
        const raw = legacyRaw();
        const originalWire = JSON.stringify(encodeEditDocument(raw));
        const sessions = sdkHistory();
        sessions[0] = { ...savedWorkoutSdkData(raw), id: 's1' };
        const originalSessions = serializeSessionsForCache(sessions);
        const edited = projectEdit(createEditPayload(raw, {
            userId: uid, sessionId: 's1', operationId: 'edit-sdk-alias-note-only',
            changes: [{ field: 'notes', value: 'Only notes' }],
        }));
        const expected = language === 'es'
            ? 'Serie 1: +5 kg extra (total 77.5 kg) x 8 repeticiones'
            : 'Set 1: +5 kg extra (total 77.5 kg) x 8 reps';
        for (const stage of ['cold-server', 'pending', 'ack', 'cold-cache']) {
            clearSavedWorkoutOverlays();
            progress.resetProgressView();
            if (stage === 'pending') setSavedWorkoutOverlays(uid, new Map([['s1', { document: edited }]]));
            if (stage === 'ack' || stage === 'cold-cache') sessions[0] = { ...savedWorkoutSdkData(edited), id: 's1' };
            const rows = applySavedWorkoutOverlays(sessions, uid);
            expect(rows.map(row => row.id)).toEqual(['s1', 's2', 's3']);
            ui.showSessionDetail(rows[0]);
            expect(document.querySelector('#session-detail-exercises strong').textContent).toBe('Pull up');
            expect(document.querySelector('#session-detail-exercises .sets-list li')?.textContent).toContain(expected);
            expect(await showProgress(sessions)).toBe('77.5');
            const cache = new ExerciseCacheManager(); cache.setUser(uid); cache.clearCache();
            sessions.slice().reverse().forEach(session => cache.processCompletedSession(session));
            expect(cache.getExerciseSuggestions('Pull up', 'two_hand', 'bodyweight')).toMatchObject({
                hasHistory: true, pendingEdit: stage === 'pending', suggestions: { peso: 5, reps: 8 },
            });
            expect(cache.getExerciseHistory('Pull up', 'two_hand', 'bodyweight')).toHaveLength(3);
        }
        expect(serializeSessionsForCache(sessions).slice(1)).toEqual(originalSessions.slice(1));
        expect(JSON.stringify(encodeEditDocument(raw))).toBe(originalWire);
        expect(ex(edited)).not.toHaveProperty('nombreEjercicio');
        expect(ex(edited)).not.toHaveProperty('tipoEjercicio');
    });

    it('rebuilds and checks the bounded server suggestion cache using alias-only records', async () => {
        const sessions = sdkHistory();
        const before = serializeSessionsForCache(sessions);
        for (const session of sessions) {
            const { id, ...data } = session;
            __firestoreState.documents.set('users/' + uid + '/sesiones_entrenamiento/' + id, data);
        }
        const cache = new ExerciseCacheManager(); cache.setUser(uid);
        expect(await cache.verifyCacheIntegrity(uid, {})).toBe(true);
        await cache.buildCacheFromHistory(uid, {});
        expect(cache.getExerciseSuggestions('Pull up', 'two_hand', 'bodyweight')).toMatchObject({
            hasHistory: true, pendingEdit: false, suggestions: { peso: 5, reps: 8 },
        });
        expect(cache.getExerciseHistory('Pull up', 'two_hand', 'bodyweight').map(row => row.sessionId)).toEqual(['s1', 's2', 's3']);
        expect(await cache.verifyCacheIntegrity(uid, {})).toBe(false);
        expect(serializeSessionsForCache(sessions)).toEqual(before);
        sessions.forEach(session => __firestoreState.documents.delete('users/' + uid + '/sesiones_entrenamiento/' + session.id));
    });

    it('keeps malformed, missing and zero values visible without manufacturing suggestion zeros', () => {
        const raw = legacyRaw();
        const sets = ex(raw).sets.arrayValue.values;
        sets.splice(0, sets.length,
            { mapValue: { fields: { weight: { stringValue: 'not-a-number' }, repeticiones: { stringValue: 'bad' } } } },
            { mapValue: { fields: {} } },
            { mapValue: { fields: { weight: { doubleValue: 0 }, repeticiones: { integerValue: '0' }, total_load: { doubleValue: 0 } } } }
        );
        const before = JSON.stringify(encodeEditDocument(raw));
        const session = { ...savedWorkoutSdkData(raw), id: 's1' };
        for (const pending of [false, true]) {
            clearSavedWorkoutOverlays();
            if (pending) setSavedWorkoutOverlays(uid, new Map([['s1', { document: raw }]]));
            const projected = applySavedWorkoutOverlays([session], uid)[0];
            expect(projected.ejercicios[0].sets[0]).toMatchObject({ peso: 'not-a-number', reps: 'bad' });
            expect(projected.ejercicios[0].sets[1]).not.toHaveProperty('peso');
            expect(projected.ejercicios[0].sets[1]).not.toHaveProperty('reps');
            expect(projected.ejercicios[0].sets[2]).toMatchObject({ peso: 0, reps: 0, pesoTotal: 0 });
            const cache = new ExerciseCacheManager(); cache.setUser(uid); cache.clearCache();
            cache.processCompletedSession(session);
            expect(cache.getExerciseSuggestions('Pull up', 'two_hand', 'bodyweight').suggestions.lastSets).toEqual([{ peso: 0, reps: 0, pesoTotal: 0 }]);
        }
        expect(JSON.stringify(encodeEditDocument(raw))).toBe(before);
        expect(session.ejercicios[0].sets[0]).not.toHaveProperty('peso');
    });
    it('preserves recorded alias values and unknown context without mutating frozen SDK inputs', () => {
        const freeze = value => {
            if (value && typeof value === 'object') {
                Object.values(value).forEach(freeze); Object.freeze(value);
            }
            return value;
        };
        const session = freeze({
            id: 'stable-id', fecha: { toDate: timestamp }, routineId: 'stable-routine',
            userWeight: '72,5', unknown: { untouched: ['context'] },
            ejercicios: [{ name: 'Pull up', type: 'strength', load_type: ' BODYWEIGHT ',
                targetSets: 0, targetReps: '', targetDuration: null, duracionRegistradaSegundos: 123,
                sets: [{ peso: 0, weight: 99, reps: 0, repeticiones: 99, totalWeight: 91, restTime: '00:00', unknown: 'set' }],
            }],
        });
        const view = applySavedWorkoutOverlays([session], uid)[0];
        expect(view).toMatchObject({ id: 'stable-id', routineId: 'stable-routine', pesoUsuario: '72,5',
            ejercicios: [{ nombreEjercicio: 'Pull up', tipoEjercicio: 'strength', tipoCarga: 'bodyweight',
                objetivoSets: 0, objetivoReps: '', duracionRegistradaSegundos: 123,
                sets: [{ peso: 0, reps: 0, pesoTotal: 91, tiempoDescanso: '00:00', unknown: 'set' }],
            }],
        });
        expect(view.fecha).toBe(session.fecha);
        expect(view.unknown).toBe(session.unknown);
        expect(view.ejercicios[0].targetDuration).toBeNull();
        expect(session.ejercicios[0]).not.toHaveProperty('tipoEjercicio');
        expect(session.ejercicios[0].sets[0]).not.toHaveProperty('pesoTotal');
    });

    it('excludes malformed measurements from Progress rather than making zero records', async () => {
        const sessions = sdkHistory();
        sessions.forEach(session => session.ejercicios[0].sets.push(
            { weight: 'not-a-number', repeticiones: 'bad' },
            { weight: null, repeticiones: null },
            {}
        ));
        expect(await showProgress(sessions)).toBe('77.5');
        for (const [metric, expected] of [['reps', '8'], ['volume', '620']]) {
            document.getElementById('metric-select').value = metric;
            await progress.updateChart();
            expect(document.querySelector('#progress-data-table tbody tr:last-child td:last-child')?.textContent).toBe(expected);
        }
    });

    it('distinguishes unavailable Progress measurements from actual zero loads and repetitions', async () => {
        const sessions = sdkHistory();
        sessions.forEach(session => { session.ejercicios[0].sets = [{}, { weight: 'bad', repeticiones: 8 }]; });
        await showProgress(sessions);
        expect(document.getElementById('progress-chart-container').classList.contains('hidden')).toBe(true);
        expect(document.getElementById('progress-no-data').classList.contains('hidden')).toBe(false);
        const cache = new ExerciseCacheManager(); cache.setUser(uid);
        sessions.forEach(session => cache.processCompletedSession(session));
        expect(cache.getExerciseSuggestions('Pull up', 'two_hand', 'bodyweight').hasHistory).toBe(false);
        sessions.forEach(session => { session.ejercicios[0].sets = [{ weight: 0, repeticiones: 0, total_load: 0 }]; });
        progress.resetProgressView();
        expect(await showProgress(sessions)).toBe('0');
        expect(document.getElementById('progress-chart-container').classList.contains('hidden')).toBe(false);
        sessions.forEach(session => cache.processCompletedSession(session));
        expect(cache.getExerciseSuggestions('Pull up', 'two_hand', 'bodyweight')).toMatchObject({
            hasHistory: true, suggestions: { peso: 0, reps: 0 },
        });
    });

    it.each([false, true])('skips invalid exercise/set entries only in read views (pending=%s)', async pending => {
        const raw = legacyRaw();
        const invalid = [
            { nullValue: null }, { stringValue: 'legacy broken entry' },
            { integerValue: '7' }, { booleanValue: false }, { arrayValue: { values: [] } },
        ];
        ex(raw).sets.arrayValue.values.unshift(...invalid);
        raw.fields.ejercicios.arrayValue.values.unshift(...invalid);
        const before = JSON.stringify(encodeEditDocument(raw));
        const sessions = sdkHistory();
        sessions[0] = { ...savedWorkoutSdkData(raw), id: 's1' };
        if (pending) setSavedWorkoutOverlays(uid, new Map([['s1', { document: raw }]]));
        const rows = applySavedWorkoutOverlays(sessions, uid);
        expect(rows.map(row => row.id)).toEqual(['s1', 's2', 's3']);
        expect(rows[0].ejercicios).toHaveLength(2);
        expect(rows[0].ejercicios[0].sets).toHaveLength(1);
        ui.showSessionDetail(rows[0]);
        expect(document.querySelectorAll('#session-detail-exercises .sets-list li')).toHaveLength(1);
        expect(document.querySelector('#session-detail-exercises strong').textContent).toBe('Pull up');
        expect(await showProgress(sessions)).toBe('77.5');
        const cache = new ExerciseCacheManager(); cache.setUser(uid);
        sessions.slice().reverse().forEach(session => cache.processCompletedSession(session));
        expect(cache.getExerciseSuggestions('Pull up', 'two_hand', 'bodyweight')).toMatchObject({
            hasHistory: true, pendingEdit: pending, suggestions: { peso: 5, reps: 8 },
        });
        expect(JSON.stringify(encodeEditDocument(raw))).toBe(before);
        expect(sessions[0].ejercicios).toHaveLength(7);
        expect(sessions[0].ejercicios[5].sets).toHaveLength(6);
    });

    it('retains valid repetitions independently when weight and volume are unavailable', async () => {
        const sessions = sdkHistory();
        sessions.forEach(session => { session.ejercicios[0].sets = [{ weight: 'bad', repeticiones: 8 }]; });
        await showProgress(sessions);
        expect(document.getElementById('progress-chart-container').classList.contains('hidden')).toBe(true);
        document.getElementById('metric-select').value = 'reps';
        await progress.updateChart();
        expect(document.querySelector('#progress-data-table tbody tr:last-child td:last-child')?.textContent).toBe('8');
        expect(document.getElementById('progress-chart-container').classList.contains('hidden')).toBe(false);
        document.getElementById('metric-select').value = 'volume';
        await progress.updateChart();
        expect(document.getElementById('progress-chart-container').classList.contains('hidden')).toBe(true);
        expect(sessions[0].ejercicios[0].sets[0]).toEqual({ weight: 'bad', repeticiones: 8 });
    });

    it('merges same-session exercise metrics without synthesizing volume from different sets', async () => {
        const sessions = sdkHistory();
        sessions.forEach(session => {
            session.ejercicios[0].sets = [{ weight: 5, totalWeight: 77.5, repeticiones: 'bad' }];
            session.ejercicios.push({ ...session.ejercicios[0], sets: [{ weight: 'bad', repeticiones: 8 }] });
        });
        expect(await showProgress(sessions)).toBe('77.5');
        document.getElementById('metric-select').value = 'reps';
        await progress.updateChart();
        expect(document.querySelector('#progress-data-table tbody tr:last-child td:last-child')?.textContent).toBe('8');
        document.getElementById('metric-select').value = 'volume';
        await progress.updateChart();
        expect(document.getElementById('progress-chart-container').classList.contains('hidden')).toBe(true);
    });

});
