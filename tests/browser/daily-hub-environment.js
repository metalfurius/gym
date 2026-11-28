// Synthetic SDK data only. The served app modules are the candidate's real files.
import { __authState, __firestoreState, MockTimestamp } from '../mocks/firebase-state.js';
import { setCalendarClock } from '../../js/utils/calendar-clock.js';

export const fixtureConfigKey = '__gym_daily_hub_browser_fixture__';
export const defaultOwner = 'browser-snapshot-A';
export const reads = [];
export function seed(owner, count, old = false) {
    const policy = { version: 1, epoch: 'gym-sync-v1-2026-11' };
    __firestoreState.documents.set('runtime_config/sync_protocol', policy);
    __firestoreState.documents.set(`users/${owner}/app_data/sync_protocol`, { ...policy });
    __firestoreState.documents.set(`users/${owner}/app_data/session_revision`, { revision: 0, lastSessionId: null });
    __firestoreState.documents.set(`users/${owner}/app_data/user_preferences`, { weeklyTargetDays: 3 });
    __firestoreState.documents.set(`users/${owner}/routines/fixture`, { name: 'Browser fixture routine', exercises: [] });
    for (let index = 0; index < count; index++) {
        __firestoreState.documents.set(`users/${owner}/sesiones_entrenamiento/session-${index}`, {
            id: 'untrusted-data-id', userId: owner,
            fecha: MockTimestamp.fromDate(new Date(old ? '2024-01-08T10:15:12.123Z' : '2026-11-19T10:00:00.000Z')),
            nombreEntrenamiento: 'Browser fixture workout', ejercicios: [], notas: 'Original browser notes',
        });
    }
}

// Authentication is synthetic, independent of the app's snapshot persistence.
// The owned runner specifies its next client's identity before page scripts run.
// Retain the LS fallback for standalone fixture use and record both for diagnosis.
export const storedStartupConfig = JSON.parse(localStorage.getItem(fixtureConfigKey) || 'null');
export const startupConfig = globalThis.__dailyHubFixtureAuth || storedStartupConfig || { owner: defaultOwner, count: 2 };
const config = startupConfig;
seed(config.owner, config.count, config.old);
__authState.currentUser = { uid: config.owner, email: `${config.owner}@example.test` };
setCalendarClock(() => new Date('2026-11-20T12:00:00.000Z'));
globalThis.Chart = class { destroy() {} };
window.confirm = () => true;
window.alert = () => {};
