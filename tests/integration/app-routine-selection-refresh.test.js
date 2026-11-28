import { afterAll, beforeAll, beforeEach, expect, it, jest } from '@jest/globals';
import { __authState, __firestoreState, __notifyAuthListeners, __resetMockFirebase, MockTimestamp } from '../mocks/firebase-state.js';
import { __resetMockFirestoreBehavior, __setMockQueryResultHandler } from '../mocks/firebase-firestore.js';
import { mountAppDom, field, until, waitForUi } from '../utils/app-harness.js';
import { seedSyncProtocol } from '../utils/sync-protocol-fixture.js';
import { localFirstCache } from '../../js/utils/local-first-cache.js';
import { offlineManager } from '../../js/utils/offline-manager.js';
import { setCalendarClock } from '../../js/utils/calendar-clock.js';

const select = () => document.getElementById('day-select');
const start = () => document.getElementById('start-session-btn');
async function authenticate(uid) {
    __authState.currentUser = uid ? { uid, email: `${uid}@example.test` } : null;
    await __notifyAuthListeners();
    await waitForUi(20);
}
function seedOwner(uid) {
    seedSyncProtocol(uid, { activated: true });
    for (const id of ['first', 'second']) {
        __firestoreState.documents.set(`users/${uid}/routines/${id}`, {
            name: `${uid} ${id}`, createdAt: MockTimestamp.now(),
            exercises: [{ name: 'Bench', type: 'strength', sets: 1, reps: '8' }],
        });
    }
}
async function deferredRefresh(mode, { removeSecond = false } = {}) {
    document.getElementById('nav-progress').click();
    await waitForUi(20);
    let unblock;
    let entered = false;
    const gate = new Promise(resolve => { unblock = resolve; });
    const readEntry = localFirstCache.getEntry.bind(localFirstCache);
    const cacheHook = jest.spyOn(localFirstCache, 'getEntry').mockImplementation(async (key, ...args) => {
        const entry = await readEntry(key, ...args);
        if (key !== 'routines:A') return entry;
        if (mode === 'server') return null;
        if (!entered) {
            entered = true;
            await gate;
        }
        return removeSecond ? { ...entry, value: entry.value.filter(routine => routine.id !== 'second') } : entry;
    });
    if (mode === 'server') {
        if (removeSecond) __firestoreState.documents.delete('users/A/routines/second');
        __setMockQueryResultHandler(async (snapshot, query) => {
            if (query.source?.path === 'users/A/routines' && !entered) {
                entered = true;
                await gate;
            }
            return snapshot;
        });
    }
    document.getElementById('nav-dashboard').click();
    await until(() => entered);
    return {
        async release() { unblock(); await waitForUi(30); },
        close() { unblock(); cacheHook.mockRestore(); __setMockQueryResultHandler(null); },
    };
}

beforeAll(async () => {
    __resetMockFirebase(); mountAppDom();
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: true });
    setCalendarClock(() => new Date(2026, 11, 11, 12));
    await import('../../js/app.js');
    document.dispatchEvent(new Event('DOMContentLoaded'));
    await waitForUi(40);
});
beforeEach(async () => {
    __resetMockFirestoreBehavior();
    await authenticate(null);
    offlineManager.clearPending(); await offlineManager.persistQueue();
    await localFirstCache.clearAll(); localStorage.clear();
    __firestoreState.documents.clear(); seedOwner('A'); seedOwner('B');
    await authenticate('A');
});
afterAll(async () => {
    jest.restoreAllMocks(); __resetMockFirestoreBehavior();
    await authenticate(null); setCalendarClock();
});

it.each(['cache', 'server'])('keeps the latest public selection when a delayed %s routine refresh completes', async mode => {
    const pending = await deferredRefresh(mode);
    try {
        field('#day-select', 'first');
        field('#day-select', 'second');
        expect(start().disabled).toBe(false);
        await pending.release();
        expect(select().value).toBe('second');
        expect(start().disabled).toBe(false);
        start().click();
        await until(() => !document.getElementById('session-view').classList.contains('hidden'));
        expect(document.getElementById('session-title').textContent).toBe('A second');
        expect(document.querySelector('input[name="weight-0-0"]')).not.toBeNull();
    } finally { pending.close(); }
});

it.each(['cache', 'server'])('disables capture when the selected routine was removed from the %s result', async mode => {
    const pending = await deferredRefresh(mode, { removeSecond: true });
    try {
        field('#day-select', 'second');
        await pending.release();
        expect(select().value).toBe('');
        expect(start().disabled).toBe(true);
        expect([...select().options].some(option => option.value === 'second')).toBe(false);
    } finally { pending.close(); }
});

it('keeps an explicit empty selection disabled during a routine refresh', async () => {
    const pending = await deferredRefresh('cache');
    try {
        field('#day-select', 'second'); field('#day-select', '');
        await pending.release();
        expect(select().value).toBe('');
        expect(start().disabled).toBe(true);
    } finally { pending.close(); }
});

it('does not let an old owner refresh replace the new owner selection with a matching routine ID', async () => {
    const pending = await deferredRefresh('cache');
    try {
        field('#day-select', 'second');
        await authenticate('B');
        expect(select().value).toBe('');
        field('#day-select', 'first');
        await pending.release();
        expect(select().value).toBe('first');
        expect(select().selectedOptions[0].textContent).toBe('B first');
        start().click();
        await until(() => !document.getElementById('session-view').classList.contains('hidden'));
        expect(document.getElementById('session-title').textContent).toBe('B first');
    } finally { pending.close(); }
});
