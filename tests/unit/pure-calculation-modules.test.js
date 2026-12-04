import { describe, expect, it } from '@jest/globals';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { normalizeQuickLogPayload, buildQuickLogSessionModel } from '../../js/utils/quick-log-capture.js';
import { buildWeeklyConsistencyTimeline, computeWeeklyConsistencyMetrics } from '../../js/utils/weekly-consistency.js';
import { computeDailyHubState } from '../../js/utils/daily-hub-state.js';

const root = fileURLToPath(new URL('../../', import.meta.url));

describe('pure calculation boundaries', () => {
    it('matches the frozen typed outputs of all 19 legacy exports in ES/EN and three timezones', () => {
        const output = execFileSync(process.execPath, ['scripts/pure-calculation-parity.mjs'], { cwd: root, encoding: 'utf8' });
        expect(JSON.parse(output)).toMatchObject({ status: 'passed', baseline: '51302b951f9c16fee0e2faaaf4bee936d5891cd0',
            exports: 19, typedComparisons: 228, zones: 3, languages: 2 });
    });

    it('imports and executes the cores with DOM, storage, network and ambient clocks denied', () => {
        const output = execFileSync(process.execPath, ['tests/fixtures/pure-core-isolation.mjs'], { cwd: root, encoding: 'utf8' });
        expect(JSON.parse(output)).toMatchObject({ status: 'passed', modules: 3 });
    });

    it('produces the exact capture wire shape using supplied dates and copy', () => {
        const now = new Date('2026-11-26T12:00:00.000Z');
        const result = normalizeQuickLogPayload({ notesText: '  First  \n\nSecond' }, { now, defaultLabel: 'Explicit', noteTitlePrefix: 'Entry' });
        expect(result).toStrictEqual({ isValid: true, errors: [], value: {
            nombreEntrenamiento: 'Explicit', fechaIso: '2026-11-26T12:00:00.000Z',
            ejercicios: [
                { nombreEjercicio: 'Entry 1', tipoEjercicio: 'other', objetivoSets: null, objetivoReps: null, objetivoDuracion: null, sets: [], notasEjercicio: 'First' },
                { nombreEjercicio: 'Entry 2', tipoEjercicio: 'other', objetivoSets: null, objetivoReps: null, objetivoDuracion: null, sets: [], notasEjercicio: 'Second' },
            ],
            quickLog: { source: 'quick_log', noteCount: 2, createdAtIso: '2026-11-26T12:00:00.000Z' },
        } });
    });

    it('keeps nested legacy, variant, goal and unknown values without re-normalizing a model', () => {
        const now = new Date('2026-11-26T12:00:00Z');
        const ejercicios = [{ name: 'Legacy', modoEjecucion: 'one_hand', tipoCarga: 'bodyweight', objetivoDuracion: 'goal',
            custom: { preserve: true }, sets: [{ weight: -12.345678901, reps: 'legacy raw', pesoTotal: 64.125, extension: ['keep'] }] }];
        const quickLog = { source: 'quick_log', noteCount: 1, extension: true };
        const timestamp = { toDate: () => now };
        expect(buildQuickLogSessionModel('owner', { fechaIso: now.toISOString(), ejercicios, quickLog }, { fromDate: () => timestamp },
            { now, defaultLabel: 'Fallback' })).toStrictEqual({ fecha: timestamp, routineId: null, nombreEntrenamiento: 'Fallback',
            userId: 'owner', ejercicios, pesoUsuario: null, quickLog });
    });

    it('counts two same-day persisted sessions, deduplicates replay and preserves frozen legacy outcomes', () => {
        const input = { now: new Date('2026-11-26T12:00:00Z'), lookbackWeeks: 2,
            sessions: [{ id: 'one', fechaIso: '2026-11-23T09:00:00Z' }, { sessionId: 'two', fechaIso: '2026-11-23T10:00:00Z' },
                { id: 'two', fechaIso: '2026-11-24T09:00:00Z' }], weeklyTargetSessions: 2, weeklyTargetBaselineSessions: 2,
            weeklyOutcomesByWeek: { '2026-11-16': { activeDays: 2, met: true } } };
        const timeline = buildWeeklyConsistencyTimeline(input).timeline;
        expect(timeline[0]).toMatchObject({ weekKey: '2026-11-16', isFrozen: true, sessionCount: 2, activeDays: 2, met: true });
        expect(timeline[1]).toMatchObject({ weekKey: '2026-11-23', isFrozen: false, sessionCount: 2, activeDays: 1, met: true });
        expect(computeWeeklyConsistencyMetrics(input)).toStrictEqual({ weeklyTargetSessions: 2, weeklyProgressSessions: 2,
            weeklyProgressLabel: '2/2', weeklyProgressMet: true, weeklyTargetDays: 2, weeklyProgressDays: 2,
            currentWeeklyStreak: 2, bestWeeklyStreak: 2 });
    });

    it('uses explicitly supplied Daily Hub copy without adding a completeness/finalization policy', () => {
        const state = computeDailyHubState({ now: new Date('2026-11-26T12:00:00Z'), sessions: [], isOnline: false, pendingCount: 2 }, {
            locale: 'en-GB', translate: (key, params) => `${key}${params ? `:${params.count}` : ''}`,
        });
        expect(state).toStrictEqual({ logsMonthCount: 0, logsTodayCount: 0, lastWorkoutDate: null,
            lastWorkoutLabel: 'dashboard.last_workout_none', routineShortcut: 'dashboard.routine_none',
            syncStatus: 'dashboard.sync_offline_queued:2', syncClass: 'sync-offline', isEmpty: true,
            weeklyTargetSessions: 3, weeklyProgressSessions: 0, weeklyTargetDays: 3, weeklyProgressDays: 0,
            weeklyProgressLabel: '0/3', weeklyProgressMet: false, currentWeeklyStreak: 0, bestWeeklyStreak: 0 });
    });

    it('requires an explicit reference clock at direct core entry points', () => {
        expect(() => normalizeQuickLogPayload({ notes: 'One' })).toThrow('explicit calculation date');
        expect(() => buildWeeklyConsistencyTimeline()).toThrow('explicit calculation date');
        expect(() => computeDailyHubState({}, { locale: 'en-GB', translate: key => key })).toThrow('explicit calculation date');
    });
});
