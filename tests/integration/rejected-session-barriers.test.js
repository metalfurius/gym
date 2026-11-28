import { afterAll, beforeAll, expect, it } from '@jest/globals';
import { __authState, __firestoreState, __notifyAuthListeners, __resetMockFirebase, MockTimestamp } from '../mocks/firebase-state.js';
import { __resetMockFirestoreBehavior, __setMockTransactionAuthorization } from '../mocks/firebase-firestore.js';
import { mountAppDom, waitForUi } from '../utils/app-harness.js';
import { seedSyncProtocol } from '../utils/sync-protocol-fixture.js';
import { setCalendarClock } from '../../js/utils/calendar-clock.js';
import { LocalFirstCache, localFirstCache } from '../../js/utils/local-first-cache.js';
import { offlineManager } from '../../js/utils/offline-manager.js';

const uid = 'rejected-barrier-owner', key = `daily-hub:${uid}:weekly`;
const authenticate = async () => {
    __authState.currentUser = { uid, email: 'rejected-barrier@example.test' };
    await __notifyAuthListeners(); await waitForUi(30);
};
beforeAll(async () => {
    __resetMockFirebase(); __resetMockFirestoreBehavior(); localStorage.clear(); mountAppDom();
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: true });
    setCalendarClock(() => new Date(2026, 10, 28, 12));
    await import('../../js/app.js'); document.dispatchEvent(new Event('DOMContentLoaded')); await waitForUi(30);
    seedSyncProtocol(uid, { activated: true }); await authenticate();
    const { writeSessionDocument } = await import('../../js/utils/session-store.js');
    const { db } = await import('../../js/firebase-config.js');
    await writeSessionDocument(db, uid, 'retained', { userId: uid, nombreEntrenamiento: 'Previously saved workout', ejercicios: [],
        fecha: MockTimestamp.fromDate(new Date(2026, 10, 28, 10)) });
    await authenticate();
});
afterAll(async () => {
    __resetMockFirestoreBehavior(); setCalendarClock();
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: true });
    __authState.currentUser = null; await __notifyAuthListeners();
});

it('recovers durable snapshots after a certified single-attempt rejection without committing or losing the retained workout', async () => {
    expect((await localFirstCache.getEntry(key))?.value.sessions).toHaveLength(1);
    const revisionPath = `users/${uid}/app_data/session_revision`;
    expect(__firestoreState.documents.get(revisionPath).revision).toBe(1);
    __setMockTransactionAuthorization(({ writes }) => {
        if (writes.some(write => write.reference.path.includes('/sesiones_entrenamiento/'))) {
            throw Object.assign(new Error('Missing or insufficient permissions'), { code: 'permission-denied' });
        }
    });
    const { saveQuickLogEntry } = await import('../../js/modules/session-manager.js');
    const result = await saveQuickLogEntry({ label: 'Rejected intent', notes: 'Single authorization rejection' });
    expect(result).toMatchObject({ ok: true, queued: true });
    const disk = await offlineManager.outbox.read();
    const intent = [...disk.intents.values()].find(entry => entry.descriptor.type === 'quicklog.save');
    expect(disk.acknowledged.has(intent.id)).toBe(false);
    expect(__firestoreState.documents.has(`users/${uid}/sesiones_entrenamiento/${intent.descriptor.payload.sessionId}`)).toBe(false);
    expect(__firestoreState.documents.get(revisionPath).revision).toBe(1);
    await authenticate();
    // Auth replay invalidates the snapshot fetched before its rejected attempt.
    // Exercise the public app connectivity refresh after its tickets settle.
    await offlineManager.notifyListeners(true);
    expect(document.getElementById('daily-hub-month-count').textContent).toBe('1');
    const cold = new LocalFirstCache();
    expect((await cold.invalidationRows()).filter(row => row.value?.pending)).toHaveLength(0);
    expect((await cold.getEntry(key))?.value.sessions).toHaveLength(1);
    expect(offlineManager.getPendingCount()).toBe(1);
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: false });
    localFirstCache.memoryCache.clear(); await authenticate();
    expect(document.getElementById('daily-hub-month-count').textContent).toBe('1');
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: true });
    __resetMockFirestoreBehavior(); await offlineManager.processPendingOperations();
    expect(offlineManager.getPendingCount()).toBe(0);
    expect((await offlineManager.outbox.read()).acknowledgements.get(intent.id)).toBe('accepted');
    expect(__firestoreState.documents.get(revisionPath).revision).toBe(2);
});
