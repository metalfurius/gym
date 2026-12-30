import { afterAll, afterEach, beforeAll, describe, expect, it, jest } from '@jest/globals';
import { __authState, __firestoreState, __notifyAuthListeners, __resetMockFirebase, MockTimestamp } from '../mocks/firebase-state.js';
import { __resetMockFirestoreBehavior, __setMockQueryResultHandler } from '../mocks/firebase-firestore.js';
import { mountAppDom, until, waitForUi } from '../utils/app-harness.js';
import { setCalendarClock } from '../../js/utils/calendar-clock.js';
import { localFirstCache } from '../../js/utils/local-first-cache.js';
import { firebaseUsageTracker } from '../../js/utils/firebase-usage-tracker.js';
import { seedSyncProtocol } from '../utils/sync-protocol-fixture.js';
import { getLocale, setLanguage } from '../../js/i18n.js';

const notice = () => document.getElementById('daily-hub-data-status');
const count = () => document.getElementById('daily-hub-month-count').textContent;
const preferencesPath = uid => 'users/' + uid + '/app_data/user_preferences';
const cacheKey = uid => 'daily-hub:' + uid + ':weekly';
const calendarCacheKey = uid => 'calendar:' + uid + ':2026-11';
const calendarDates = ['2026-11-16', '2026-11-17', '2026-11-18'];
const setOnline = (online, dispatch = true) => {
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: online });
    if (dispatch) window.dispatchEvent(new Event(online ? 'online' : 'offline'));
};
const session = (uid, index) => ({
    userId: uid, sessionId: 'session-' + index, nombreEntrenamiento: 'Hub ' + index, ejercicios: [],
    fecha: MockTimestamp.fromDate(new Date(2026, 10, 16 + index, 10)),
});
function seed(uid, sessions = 3) {
    seedSyncProtocol(uid);
    for (let index = 0; index < sessions; index++) {
        __firestoreState.documents.set('users/' + uid + '/sesiones_entrenamiento/session-' + index, session(uid, index));
    }
    __firestoreState.documents.set(preferencesPath(uid), { weeklyTargetDays: 3, untouched: 'metadata' });
    for (const id of ['routine-one', 'routine-two']) {
        __firestoreState.documents.set('users/' + uid + '/routines/' + id, { name: id, exercises: [], createdAt: MockTimestamp.now() });
    }
}
async function authenticate(uid) {
    __authState.currentUser = uid ? { uid, email: uid + '@example.test' } : null;
    await __notifyAuthListeners();
    await waitForUi(20);
}
function chooseLanguage(language) {
    const select = document.getElementById('language-select');
    select.value = language;
    select.dispatchEvent(new Event('change', { bubbles: true }));
}
function chooseRoutine() {
    const select = document.getElementById('day-select');
    select.value = 'routine-two';
    select.dispatchEvent(new Event('change', { bubbles: true }));
}
async function warmHub(uid, language = 'es') {
    seed(uid);
    await authenticate(uid);
    chooseLanguage(language);
    document.getElementById('nav-dashboard').click();
    await until(() => count() === '3' && notice().classList.contains('hidden')
        && [...document.getElementById('day-select').options].some(option => option.value === 'routine-two'));
    // Authentication also schedules the debounced calendar. The hub being
    // ready does not prove that the calendar's online reads have finished.
    await waitForWarmCalendar(uid);
    expect((await localFirstCache.getEntry(cacheKey(uid))).value.sessions).toHaveLength(3);
}
function calendarIsWarm(entry, uid) {
    const metadata = entry?.metadata;
    const activity = entry?.value;
    const month = new Date(2026, 10, 1).toLocaleDateString(getLocale(), { month: 'long', year: 'numeric' });
    const activeDays = [...document.querySelectorAll('#activity-calendar .day-cell:not(.is-placeholder):not(.level-0)')]
        .map(cell => cell.textContent);
    return __authState.currentUser?.uid === uid && metadata?.ownerId === uid
        && metadata.year === 2026 && metadata.month === 11 && metadata.complete === true
        && activity && Object.keys(activity).length === calendarDates.length
        && calendarDates.every(date => activity[date]?.count === 1)
        && document.getElementById('current-month-display').textContent === month
        && !document.getElementById('activity-calendar-container').classList.contains('hidden')
        && document.getElementById('calendar-loading-spinner').classList.contains('hidden')
        && !document.getElementById('calendar-data-status')
        && activeDays.join(',') === '16,17,18';
}
async function waitForWarmCalendar(uid) {
    // app-harness.until accepts only synchronous predicates; an async predicate
    // would pass immediately. Await verified cache reads under one deadline.
    const timeoutMs = 3000;
    const deadline = Date.now() + timeoutMs;
    const failure = new Error('Current owner November calendar did not finish warming');
    let timer;
    const expired = new Promise((_, reject) => { timer = setTimeout(() => reject(failure), timeoutMs); });
    try {
        while (Date.now() < deadline) {
            const entry = await Promise.race([localFirstCache.getEntry(calendarCacheKey(uid)), expired]);
            if (Date.now() < deadline && calendarIsWarm(entry, uid)) return;
            await Promise.race([waitForUi(10), expired]);
        }
        throw failure;
    } finally { clearTimeout(timer); }
}
function addRemoteSession(uid) {
    __firestoreState.documents.set('users/' + uid + '/sesiones_entrenamiento/session-3', session(uid, 3));
    __firestoreState.documents.set('users/' + uid + '/app_data/session_revision', { revision: 1, lastSessionId: 'session-3' });
    __firestoreState.documents.set('users/' + uid + '/session_mutations/session-3/receipts/create', {
        sessionId: 'session-3', kind: 'create', changed: true, revision: 1,
    });
}
function holdHubReads() {
    let release; let held = 0;
    const gate = new Promise(resolve => { release = resolve; });
    __setMockQueryResultHandler((snapshot, source) => {
        if (source.constraints?.some(constraint => constraint.__constraint === 'limit' && constraint.count === 1501)) {
            held++;
            return gate.then(() => snapshot);
        }
        return snapshot;
    });
    return { release, held: () => held };
}

describe('Daily Hub connectivity and invalidation through public application controls', () => {
    beforeAll(async () => {
        __resetMockFirebase();
        mountAppDom();
        setOnline(true, false);
        setCalendarClock(() => new Date(2026, 10, 20, 12));
        await import('../../js/app.js');
        document.dispatchEvent(new Event('DOMContentLoaded'));
        await waitForUi(50);
    });
    afterEach(async () => {
        jest.restoreAllMocks();
        __resetMockFirestoreBehavior();
        await authenticate(null);
        setOnline(true);
        setLanguage('es');
        await waitForUi(20);
    });
    afterAll(() => setCalendarClock());

    it('does not finish warming while the actual monthly calendar query is held', async () => {
        const uid = 'hub-delayed-monthly-calendar';
        let release; let held = 0; let released = false; let incompleteReads = 0;
        const gate = new Promise(resolve => { release = resolve; });
        __setMockQueryResultHandler((snapshot, source) => {
            const constraints = source.constraints || [];
            if (source.source?.path === 'users/' + uid + '/sesiones_entrenamiento'
                && constraints.some(c => c.__constraint === 'where' && c.field === 'fecha' && c.operator === '>='
                    && c.value.toDate().getTime() === new Date(2026, 10, 1).getTime())
                && constraints.some(c => c.__constraint === 'where' && c.field === 'fecha' && c.operator === '<'
                    && c.value.toDate().getTime() === new Date(2026, 11, 1).getTime())
                && constraints.some(c => c.__constraint === 'limit' && c.count === 1501)) {
                held++;
                return gate.then(() => snapshot);
            }
            return snapshot;
        });
        const getEntry = localFirstCache.getEntry.bind(localFirstCache);
        const cacheReads = jest.spyOn(localFirstCache, 'getEntry').mockImplementation(async (key, ...args) => {
            const entry = await getEntry(key, ...args);
            if (key === calendarCacheKey(uid) && held > 0 && !released && !entry) incompleteReads++;
            return entry;
        });
        let settled = false;
        const warming = warmHub(uid, 'en').finally(() => { settled = true; });
        // Observe an early rejection in the awaited warming below, not as an
        // unhandled rejection while the mock query is intentionally blocked.
        void warming.catch(() => {});
        try {
            await until(() => held > 0 && incompleteReads >= 2);
            expect(count()).toBe('3');
            expect(notice().classList.contains('hidden')).toBe(true);
            expect(settled).toBe(false);
            expect(await getEntry(calendarCacheKey(uid))).toBeNull();
            expect(document.getElementById('calendar-loading-spinner').classList.contains('hidden')).toBe(false);
            expect(settled).toBe(false);
            released = true;
            release();
            await warming;
            expect(calendarIsWarm(await getEntry(calendarCacheKey(uid)), uid)).toBe(true);
        } finally {
            released = true;
            release();
            await warming.catch(() => {});
            cacheReads.mockRestore();
        }
    });

    it.each([['es', 'selection'], ['en', 'selection'], ['es', 'navigation'], ['en', 'navigation']])(
        'keeps warm data visibly limited through offline %s %s and language changes', async (language, route) => {
            const uid = 'hub-offline-' + language + '-' + route;
            await warmHub(uid, language);
            const preferences = JSON.stringify(__firestoreState.documents.get(preferencesPath(uid)));
            const lastWorkout = document.getElementById('daily-hub-last-workout').textContent;
            expect(lastWorkout).toContain('18');
            expect(lastWorkout).toContain('2026');
            const reads = jest.spyOn(firebaseUsageTracker, 'trackRead');
            const writes = jest.spyOn(firebaseUsageTracker, 'trackWrite');
            setOnline(false);
            expect(notice().classList.contains('hidden')).toBe(false);
            if (route === 'selection') chooseRoutine();
            else {
                document.getElementById('nav-manage-routines').click();
                document.getElementById('nav-dashboard').click();
            }
            await waitForUi(80);
            expect(notice().classList.contains('hidden')).toBe(false);
            expect(notice().textContent).toContain(language === 'es' ? 'Resumen limitado' : 'Limited summary');
            expect(count()).toBe('3');
            expect(document.getElementById('daily-hub-last-workout').textContent).toBe(lastWorkout);
            const alternate = language === 'es' ? 'en' : 'es';
            chooseLanguage(alternate);
            await waitForUi(30);
            expect(notice().classList.contains('hidden')).toBe(false);
            expect(notice().textContent).toContain(alternate === 'es' ? 'Resumen limitado' : 'Limited summary');
            expect(count()).toBe('3');
            expect(JSON.stringify(__firestoreState.documents.get(preferencesPath(uid)))).toBe(preferences);
            expect(reads).not.toHaveBeenCalled();
            expect(writes).not.toHaveBeenCalled();
        }
    );

    it('rechecks offline connectivity on a memory hit before an offline event arrives', async () => {
        await warmHub('hub-offline-before-event');
        const reads = jest.spyOn(firebaseUsageTracker, 'trackRead');
        setOnline(false, false);
        chooseRoutine();
        await until(() => !notice().classList.contains('hidden'));
        expect(count()).toBe('3');
        expect(reads).not.toHaveBeenCalled();
    });

    it.each(['invalidation', 'reconnect'])('waits for a verified refreshed snapshot after %s', async reason => {
        const uid = 'hub-refresh-' + reason;
        await warmHub(uid);
        addRemoteSession(uid);
        if (reason === 'invalidation') await localFirstCache.remove(cacheKey(uid));
        else setOnline(false);
        const gate = holdHubReads();
        try {
            if (reason === 'invalidation') chooseRoutine();
            else setOnline(true);
            await until(() => gate.held() > 0);
            expect(notice().classList.contains('hidden')).toBe(false);
            expect(count()).toBe('3');
            gate.release();
            await until(() => count() === '4' && notice().classList.contains('hidden'));
            const persisted = await localFirstCache.getEntry(cacheKey(uid));
            expect(persisted.value.sessions).toHaveLength(4);
            expect(persisted.value.sessionRevision).toBe(1);
            expect(persisted.value.complete).toBe(true);
        } finally { gate.release(); }
    });

    it('does not expose warm rows from a previous account during an offline switch', async () => {
        await warmHub('hub-offline-owner-A');
        setOnline(false);
        seedSyncProtocol('hub-offline-owner-B');
        await authenticate('hub-offline-owner-B');
        document.getElementById('nav-dashboard').click();
        await until(() => count() === '0' && !notice().classList.contains('hidden'));
        expect(document.getElementById('daily-hub-last-workout').textContent).not.toContain('Hub');
        expect([...document.getElementById('day-select').options].some(option => option.value === 'routine-two')).toBe(false);
    });
});
