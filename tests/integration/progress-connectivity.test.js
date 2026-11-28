import { afterAll, afterEach, beforeAll, describe, expect, it, jest } from '@jest/globals';
import { __authState, __firestoreState, __notifyAuthListeners, __resetMockFirebase, MockTimestamp } from '../mocks/firebase-state.js';
import { __resetMockFirestoreBehavior } from '../mocks/firebase-firestore.js';
import { mountAppDom, until, waitForUi } from '../utils/app-harness.js';
import { setCalendarClock } from '../../js/utils/calendar-clock.js';
import { setLanguage } from '../../js/i18n.js';
import { seedSyncProtocol } from '../utils/sync-protocol-fixture.js';
import { firebaseUsageTracker } from '../../js/utils/firebase-usage-tracker.js';

const status = () => document.getElementById('progress-data-status');
const periodOption = () => document.querySelector('#period-select option[value="all"]');
const tableValues = () => [...(document.querySelector('#progress-data-table tbody')?.rows || [])].map(row => row.cells[1].textContent);
const setOnline = (online, dispatch = true) => {
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: online });
    if (dispatch) window.dispatchEvent(new Event(online ? 'online' : 'offline'));
};
const session = (uid, index, weight = 50.5 + index) => ({
    sessionId: 'session-' + index,
    userId: uid,
    fecha: MockTimestamp.fromDate(new Date(2026, 10, 9 + index, 10)),
    nombreEntrenamiento: 'Progress fixture',
    pesoUsuario: 75.3,
    ejercicios: [{ nombreEjercicio: 'Bench', tipoEjercicio: 'strength', modoEjecucion: 'two_hand',
        tipoCarga: 'external', sets: [{ peso: weight, reps: 8 }] }],
});
function seed(uid) {
    seedSyncProtocol(uid);
    for (let index = 0; index < 3; index++) {
        __firestoreState.documents.set('users/' + uid + '/sesiones_entrenamiento/session-' + index, session(uid, index));
    }
    __firestoreState.documents.set('users/' + uid + '/app_data/user_preferences', { weeklyTargetDays: 3 });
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
async function warmProgress(uid, language = 'es') {
    chooseLanguage(language);
    seed(uid);
    await authenticate(uid);
    document.getElementById('nav-progress').click();
    await until(() => document.getElementById('exercise-select').textContent.includes('Bench'));
    document.getElementById('period-select').value = 'all';
    document.getElementById('metric-select').value = 'weight';
    const select = document.getElementById('exercise-select');
    select.value = [...select.options].find(option => option.value).value;
    select.dispatchEvent(new Event('change', { bubbles: true }));
    await until(() => document.getElementById('session-count').textContent === '3'
        && !document.getElementById('progress-stats').classList.contains('hidden')
        && tableValues().length === 3);
    await waitForUi(20);
    expect(status().classList.contains('hidden')).toBe(true);
    expect(periodOption().textContent).toBe(language === 'es' ? 'Todo el historial' : 'All history');
    expect(tableValues()).toEqual(['50.5', '51.5', '52.5']);
}

describe('Progress connectivity presentation through the real application', () => {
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

    it.each(['es', 'en'])('keeps warm data but immediately marks it limited offline, including cached navigation and language changes (%s)', async language => {
        await warmProgress('offline-warm-' + language, language);
        const values = tableValues();
        const reads = jest.spyOn(firebaseUsageTracker, 'trackRead');
        setOnline(false);
        await until(() => !status().classList.contains('hidden'));
        expect(periodOption().textContent).toBe(language === 'es' ? 'Historial disponible' : 'Available history');
        expect(status().textContent).toContain('300');
        expect(tableValues()).toEqual(values);
        expect(document.getElementById('session-count').textContent).toBe('3');
        document.getElementById('nav-dashboard').click();
        document.getElementById('nav-progress').click();
        await waitForUi(50);
        expect(status().classList.contains('hidden')).toBe(false);
        expect(periodOption().textContent).toBe(language === 'es' ? 'Historial disponible' : 'Available history');
        expect(tableValues()).toEqual(values);
        const alternate = language === 'es' ? 'en' : 'es';
        chooseLanguage(alternate);
        await waitForUi(30);
        expect(status().classList.contains('hidden')).toBe(false);
        expect(periodOption().textContent).toBe(alternate === 'es' ? 'Historial disponible' : 'Available history');
        expect(tableValues()).toEqual(values);
        expect(reads).not.toHaveBeenCalled();
    });

    it('rechecks connection on a chart-memory hit even before a connectivity event is delivered', async () => {
        await warmProgress('chart-offline-before-event');
        const reads = jest.spyOn(firebaseUsageTracker, 'trackRead');
        setOnline(false, false);
        const metric = document.getElementById('metric-select');
        metric.value = 'reps';
        metric.dispatchEvent(new Event('change', { bubbles: true }));
        await until(() => tableValues().length === 3 && tableValues().every(value => value === '8') && !status().classList.contains('hidden'));
        expect(document.getElementById('session-count').textContent).toBe('3');
        expect(periodOption().textContent).toBe('Historial disponible');
        expect(reads).not.toHaveBeenCalled();
    });

    it('retains the limited state on reconnection until a refreshed server history has replaced it', async () => {
        const uid = 'progress-reconnect-refresh';
        await warmProgress(uid);
        setOnline(false);
        await until(() => !status().classList.contains('hidden'));
        // Model a different device's coherent atomic create while this client is offline.
        __firestoreState.documents.set('users/' + uid + '/sesiones_entrenamiento/session-3', session(uid, 3, 99.5));
        __firestoreState.documents.set('users/' + uid + '/app_data/session_revision', { revision: 1, lastSessionId: 'session-3' });
        __firestoreState.documents.set('users/' + uid + '/session_mutations/session-3/receipts/create', {
            sessionId: 'session-3', kind: 'create', changed: true, revision: 1,
        });
        setOnline(true);
        expect(status().classList.contains('hidden')).toBe(false);
        await until(() => document.getElementById('session-count').textContent === '4' && status().classList.contains('hidden'));
        expect(periodOption().textContent).toBe('Todo el historial');
        expect(tableValues()).toContain('99.5');
    });

    it('does not present another account\'s warm rows or completeness after an offline account switch', async () => {
        await warmProgress('progress-offline-owner-A');
        setOnline(false);
        seedSyncProtocol('progress-offline-owner-B');
        await authenticate('progress-offline-owner-B');
        document.getElementById('nav-progress').click();
        await until(() => !status().classList.contains('hidden') && document.getElementById('progress-loading').classList.contains('hidden'));
        expect([...document.getElementById('exercise-select').options].some(option => option.textContent.includes('Bench'))).toBe(false);
        expect(document.getElementById('progress-stats').classList.contains('hidden')).toBe(true);
        expect(document.getElementById('progress-data-table')).toBeNull();
        expect(periodOption().textContent).toBe('Historial disponible');
    });
});
