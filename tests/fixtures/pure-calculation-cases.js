// Fixed public-API inputs, shared by the immutable-baseline comparison and the
// candidate fixture check. No production calculation is duplicated here.
export const PURE_CALCULATION_CLOCK = '2026-11-27T12:34:56.789Z';

export function pureCalculationCases(api) {
    const date = value => new Date(value);
    const timestamp = value => ({ toDate: () => date(value) });
    const now = date('2026-11-26T12:00:00.000Z');
    const sessions = [
        { id: 'monday-one', fecha: timestamp('2026-11-23T09:00:00.000Z') },
        { id: 'monday-two', fechaIso: '2026-11-23T10:00:00.000Z' },
        { sessionId: 'monday-two', fecha: date('2026-11-24T11:00:00.000Z') },
        { persistedSessionId: 'wednesday', quickLog: { createdAtIso: '2026-11-25T09:00:00.000Z' } },
        { fechaIso: '2026-11-25T09:00:00.000Z' },
        { fechaIso: '2026-11-25T09:00:00.000Z' },
        { id: 'previous', fecha: date('2026-11-20T09:00:00.000Z') },
        { id: 'future', fecha: date('2026-11-28T09:00:00.000Z') },
        { id: 'ancient', fecha: date('2024-01-01T09:00:00.000Z') },
        { id: 'invalid', fecha: 'not-a-date' },
    ];
    const weekly = { now, sessions, lookbackWeeks: 3, weeklyTargetDays: 7, weeklyTargetBaselineSessions: 4,
        weeklyTargetsByWeek: { '2026-11-23': { targetDays: 3, savesUsed: 6, extra: 'retained outside calculation' } },
        weeklyOutcomesByWeek: { '2026-11-16': { activeDays: 1, met: false, targetDays: 1 } } };
    const variantPayload = { nombreEntrenamiento: '', fechaIso: '2026-03-29T01:30:00.000Z',
        ejercicios: [{ name: 'Legacy exercise', nombreEjercicio: 'Dominada', tipoEjercicio: 'strength',
            modoEjecucion: 'one_hand', tipoCarga: 'bodyweight', objetivoDuracion: 'goal only',
            notasEjercicio: '<literal> & note', custom: { keep: true },
            sets: [{ peso: -12.345678901, reps: 8, pesoTotal: 63.054321099, tiempoDescanso: '01:30', legacy: 'keep' }] }],
        quickLog: { source: 'quick_log', noteCount: 1, createdAtIso: PURE_CALCULATION_CLOCK, extra: 'keep' } };
    const cases = [
        ['notes-multiline', () => api.splitQuickLogNotes('  Uno\r\n\r\n Dos\n ' )],
        ['notes-array', () => api.splitQuickLogNotes([' Uno ', '', null, 12, ' Dos '])],
        ['date-invalid-fallback', () => api.normalizeQuickLogDate('not-a-date', now)],
        ['date-double-invalid-clock', () => api.normalizeQuickLogDate('not-a-date', 'also invalid')],
        ['date-timestamp', () => api.normalizeQuickLogDate(timestamp('2026-03-29T01:30:00.000Z'), now)],
        ['date-number', () => api.normalizeQuickLogDate(0, now)],
        ['datetime-local', () => api.toDatetimeLocalValue(date('2026-10-25T01:30:00.000Z'))],
        ['datetime-default-clock', () => api.toDatetimeLocalValue()],
        ['payload-local-date', () => api.normalizeQuickLogPayload({ notesText: ' Sentadilla\nPlancha 45s ', dateTime: '2026-03-29T03:30' }, { now })],
        ['payload-legacy-date', () => api.normalizeQuickLogPayload({ label: '  Día libre  ', exerciseNotes: [' caminar ', ' bici '], fecha: timestamp('2026-10-25T01:30:00.000Z') }, { now })],
        ['payload-invalid-date', () => api.normalizeQuickLogPayload({ notes: [' Uno '], fechaIso: 'invalid' }, { now })],
        ['payload-invalid-notes', () => api.normalizeQuickLogPayload({ label: 'Empty', notes: '\n  \n' }, { now })],
        ['payload-default-clock', () => api.normalizeQuickLogPayload({ notesText: 'Default clock' })],
        ['wire-variant-model', () => api.buildQuickLogSessionModel('fixture-owner', variantPayload, { fromDate: value => ({ seconds: value.getTime() / 1000, toDate: () => value }) })],
        ['wire-fallback-timestamp', () => api.buildQuickLogSessionModel('fixture-owner', { ejercicios: [{ notasEjercicio: 'legacy' }], fechaIso: 'invalid' })],
        ['identity-aliases', () => [{ id: ' id ', sessionId: 'fallback' }, { sessionId: 'queue-id' }, { persistedSessionId: 42 }, { id: '', sessionId: 'not-used' }, {}].map((value, index) => api.getPersistedSessionIdentity(value, index))],
        ['target-normalization', () => [undefined, null, '4x', '2.9', -1, 99, 'bad'].map(value => [api.normalizeWeeklyTargetDays(value), api.normalizeWeeklyTargetSessions(value, 6)])],
        ['weekday-default-clock', () => api.getIsoWeekday()],
        ['week-invalid-default-clock', () => api.getWeekKeyForDate('invalid')],
        ['window-default-clock', () => api.getWeeklyConsistencyWindowStartDate()],
        ['window-explicit', () => api.getWeeklyConsistencyWindowStartDate(now, 3)],
        ['weekly-mixed-legacy-frozen', () => api.buildWeeklyConsistencyTimeline(weekly)],
        ['weekly-mixed-metrics', () => api.computeWeeklyConsistencyMetrics(weekly)],
        ['weekly-default-clock', () => api.computeWeeklyConsistencyMetrics({ sessions: [] })],
        ['weekly-unfinished-current', () => api.computeWeeklyConsistencyMetrics({ now, lookbackWeeks: 2, weeklyTargetSessions: 3,
            sessions: [{ id: 'old-1', fechaIso: '2026-11-16T09:00:00Z' }, { id: 'old-2', fechaIso: '2026-11-16T10:00:00Z' },
                { id: 'old-3', fechaIso: '2026-11-18T09:00:00Z' }, { id: 'new-1', fechaIso: '2026-11-23T09:00:00Z' }] })],
        ['hub-mixed', () => api.computeDailyHubState({ ...weekly, routines: [{ id: 'r1', name: ' First ' }, { id: 'r2', name: ' Selected ' }], selectedRoutineId: ' r2 ', isOnline: true, pendingCount: '2.8' })],
        ['hub-empty-online', () => api.computeDailyHubState({ now, sessions: [], routines: [], isOnline: true, pendingCount: -1 })],
        ['hub-empty-offline', () => api.computeDailyHubState({ now, sessions: [], routines: [], isOnline: false })],
        ['hub-offline-queued', () => api.computeDailyHubState({ ...weekly, isOnline: false, pendingCount: 3 })],
        ['hub-default-clock', () => api.computeDailyHubState()],
    ];
    for (const instant of ['2026-03-29T00:30:00Z', '2026-03-29T01:30:00Z', '2026-03-29T22:30:00Z',
        '2026-03-30T00:00:00Z', '2026-10-25T00:30:00Z', '2026-10-25T01:30:00Z', '2026-10-25T23:30:00Z', '2026-12-31T23:30:00Z']) {
        cases.push([`calendar-${instant}`, () => ({ week: api.getWeekKeyForDate(date(instant)),
            weekday: api.getIsoWeekday(date(instant)), window: api.getWeeklyConsistencyWindowStartDate(date(instant), 52),
            local: api.toDatetimeLocalValue(date(instant)) })]);
    }
    return cases;
}
