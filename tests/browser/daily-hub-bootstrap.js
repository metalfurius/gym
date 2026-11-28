import { fixtureConfigKey, seed, reads, startupConfig, storedStartupConfig } from './daily-hub-environment.js';
import * as app from '../../js/app.js';
import { __authState, __firestoreState, __notifyAuthListeners } from '../mocks/firebase-state.js';
import { localFirstCache } from '../../js/utils/local-first-cache.js';
import { dailyHubSnapshotKey } from '../../js/utils/daily-hub-snapshot.js';

window.dailyHubFixture = {
    reads,
    app,
    async auth(owner, count = 0) {
        seed(owner, count);
        localStorage.setItem(fixtureConfigKey, JSON.stringify({ owner, count }));
        __authState.currentUser = { uid: owner, email: `${owner}@example.test` };
        await __notifyAuthListeners();
    },
    configureNextStart(owner, count) { localStorage.setItem(fixtureConfigKey, JSON.stringify({ owner, count })); },
    snapshot(owner) { return localFirstCache.get(dailyHubSnapshotKey(owner)); },
    putSnapshot(owner, snapshot) { return localFirstCache.set(dailyHubSnapshotKey(owner), snapshot, { requireDurable: true }); },
    async nativeCopies(owner) {
        const key = dailyHubSnapshotKey(owner);
        const local = JSON.parse(localStorage.getItem(`gym-tracker-local-cache:${key}`) || 'null');
        const disk = await new Promise((resolve, reject) => {
            const opening = indexedDB.open('gym-tracker-local-cache', 1);
            opening.onerror = () => reject(opening.error);
            opening.onsuccess = () => {
                const db = opening.result;
                const request = db.transaction('entries', 'readonly').objectStore('entries').get(key);
                request.onsuccess = () => { resolve(request.result || null); db.close(); };
                request.onerror = () => { reject(request.error); db.close(); };
            };
        });
        return { local: local?.value || null, indexedDb: disk?.value || null };
    },
    async refresh(forceRefresh = false) { await app.refreshDailyHub(__authState.currentUser, { forceRefresh }); },
    state() {
        const status = document.getElementById('daily-hub-snapshot-status');
        return { online: navigator.onLine, owner: __authState.currentUser?.uid, startupConfig, storedStartupConfig,
            nextStartConfig: JSON.parse(localStorage.getItem(fixtureConfigKey) || 'null'),
            monthCount: document.getElementById('daily-hub-month-count').textContent,
            weeklyProgress: document.getElementById('daily-hub-weekly-progress').textContent,
            status: status.textContent, fetchedAt: status.dataset.fetchedAt, cacheState: status.dataset.cacheState,
            limited: !document.getElementById('daily-hub-data-status').classList.contains('hidden'),
            preferences: __firestoreState.documents.get(`users/${__authState.currentUser?.uid}/app_data/user_preferences`),
            reads: [...reads], serviceWorker: navigator.serviceWorker.controller?.scriptURL || null };
    },
};
