import assert from 'node:assert/strict';

const RealDate = Date;
const now = new RealDate('2026-11-26T12:00:00.000Z');
const denied = name => { throw new Error(`Pure calculation touched ${name}`); };
for (const name of ['document', 'window', 'localStorage', 'sessionStorage', 'navigator']) {
    Object.defineProperty(globalThis, name, { configurable: true, get: () => denied(name) });
}
globalThis.fetch = () => denied('fetch');
globalThis.Date = class extends RealDate {
    constructor(...args) {
        if (args.length === 0) denied('ambient Date');
        super(...args);
    }
    static now() { return denied('Date.now'); }
    static [Symbol.hasInstance](value) { return value instanceof RealDate; }
};

const capture = await import('../../js/utils/quick-log-capture.js');
const weekly = await import('../../js/utils/weekly-consistency.js');
const hub = await import('../../js/utils/daily-hub-state.js');
const parsed = capture.normalizeQuickLogPayload({ notesText: ' One\nTwo ' }, {
    now, defaultLabel: 'Explicit label', noteTitlePrefix: 'Entry',
});
assert.equal(parsed.value.fechaIso, now.toISOString());
assert.equal(parsed.value.ejercicios[0].nombreEjercicio, 'Entry 1');
const model = capture.buildQuickLogSessionModel('fixture-owner', parsed.value, { fromDate: value => ({ toDate: () => value }) }, { now });
assert.equal(model.fecha.toDate().toISOString(), now.toISOString());
const sessions = [{ id: 'one', fechaIso: '2026-11-23T09:00:00Z' }, { id: 'two', fechaIso: '2026-11-23T10:00:00Z' }];
assert.equal(weekly.computeWeeklyConsistencyMetrics({ now, sessions, weeklyTargetSessions: 2 }).weeklyProgressSessions, 2);
const state = hub.computeDailyHubState({ now, sessions, weeklyTargetSessions: 2 }, {
    locale: 'en-GB', translate: key => key,
});
assert.equal(state.logsMonthCount, 2);
assert.equal(state.weeklyProgressSessions, 2);
console.log(JSON.stringify({ status: 'passed', denied: ['DOM', 'storage', 'navigator', 'fetch', 'ambient clock'], modules: 3 }));
