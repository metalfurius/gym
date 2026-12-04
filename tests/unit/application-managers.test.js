import { afterEach, describe, expect, it, jest } from '@jest/globals';
import { createWeeklyPreferencesManager } from '../../js/modules/weekly-preferences-manager.js';
import { createDailyHubManager } from '../../js/modules/daily-hub-manager.js';
import { DailyHubSnapshotCache } from '../../js/utils/daily-hub-snapshot.js';

const defer = () => { let resolve; const promise = new Promise(yes => { resolve = yes; }); return { promise, resolve }; };
const nowIso = '2026-11-27T12:00:00.000Z';
function adapters() {
    const owner = { uid: 'A', generation: 1 };
    const captureScope = uid => ({ uid, generation: owner.generation });
    const isScopeCurrent = (scope, uid) => scope.uid === uid && scope.generation === owner.generation;
    const handlers = new Map();
    const queue = { registerOperationHandler: jest.fn((type, handler) => handlers.set(type, handler)),
        restorePersistedQueue: jest.fn(async () => {}), getOrderedPendingOperations: () => [],
        checkOnline: () => false, getConflictCount: () => 0, getPendingCount: () => 0 };
    const cache = { getEntry: jest.fn(async () => null), set: jest.fn(async () => {}) };
    const renderControl = jest.fn(); const renderConflicts = jest.fn();
    const config = { db: {}, getUser: () => ({ uid: owner.uid }), captureScope, isScopeCurrent,
        queue, cache, calendarNow: () => new Date(nowIso), elapsedNow: () => Date.parse(nowIso),
        trackRead: jest.fn(), logger: { warn: jest.fn(), error: jest.fn() },
        t: key => key, toast: { error: jest.fn(), warning: jest.fn() },
        renderControl, renderConflicts, renderCompleteness: jest.fn(), showSaving: jest.fn(), hideSaving: jest.fn(),
        hasPendingEdits: () => false, refreshDailyHub: jest.fn(), invalidateDailyHub: jest.fn() };
    return { config, owner, handlers, queue, cache, renderControl, renderConflicts };
}

afterEach(() => jest.restoreAllMocks());

describe('explicit application manager ownership/lifecycle boundaries', () => {
    it('constructs without side effects and registers the two owned replay handlers exactly once on explicit initialization', async () => {
        const a = adapters(); const weekly = createWeeklyPreferencesManager(a.config);
        createDailyHubManager({ ...a.config, getOwnerId: () => a.owner.uid, weeklyPreferences: weekly,
            getHistorySessions: () => [], getRoutines: () => [], getSelectedRoutineId: () => '',
            applySavedWorkoutOverlays: sessions => sessions, canRender: () => true,
            render: jest.fn(), renderState: jest.fn(), renderSyncState: jest.fn() });
        expect(a.queue.registerOperationHandler).not.toHaveBeenCalled();
        expect(a.cache.getEntry).not.toHaveBeenCalled(); expect(a.cache.set).not.toHaveBeenCalled();
        expect(a.renderControl).not.toHaveBeenCalled(); expect(a.config.trackRead).not.toHaveBeenCalled();
        weekly.initialize(); weekly.initialize();
        expect(a.queue.registerOperationHandler.mock.calls.map(([type]) => type)).toEqual([
            'preferences.saveWeeklyTarget', 'preferences.syncWeeklyState',
        ]);
        for (const handler of a.handlers.values()) {
            await expect(handler({ userId: 'B', updatedAtIso: nowIso })).rejects.toMatchObject({ code: 'sync/owner-changed' });
        }
        expect(a.config.refreshDailyHub).not.toHaveBeenCalled(); expect(a.cache.getEntry).not.toHaveBeenCalled();
    });

    it('discards an old cache read even when the same UID returns after account ABA', async () => {
        const a = adapters(); const held = defer();
        a.cache.getEntry.mockImplementationOnce(() => held.promise);
        const weekly = createWeeklyPreferencesManager(a.config);
        const old = weekly.fetch({ uid: 'A' });
        await Promise.resolve();
        a.owner.uid = 'B'; a.owner.generation++; weekly.resetRuntime(); await weekly.fetch({ uid: 'B' });
        a.owner.uid = 'A'; a.owner.generation++; weekly.resetRuntime(); await weekly.fetch({ uid: 'A' });
        a.renderControl.mockClear();
        held.resolve({ value: { ownerId: 'A', weeklyTargetDays: 6 } }); await old;
        expect(weekly.getTarget()).toBe(3); expect(a.renderControl).not.toHaveBeenCalled();
        expect(a.cache.set).not.toHaveBeenCalled();
    });

    it('passes one captured calendar Date through repository, finalization and assembly while retaining the result envelope', async () => {
        const a = adapters(); const held = defer();
        const load = jest.spyOn(DailyHubSnapshotCache.prototype, 'load').mockImplementation(() => held.promise);
        let calendarIso = nowIso;
        const weekly = { finalize: jest.fn(async () => {}), selectTarget: jest.fn(),
            getState: () => ({ weeklyTargetDays: 4, weeklyTargetsByWeek: {}, weeklyOutcomesByWeek: {} }) };
        const render = jest.fn();
        const daily = createDailyHubManager({ ...a.config, calendarNow: () => new Date(calendarIso),
            getOwnerId: () => a.owner.uid, weeklyPreferences: weekly,
            getHistorySessions: () => [], getRoutines: () => [], getSelectedRoutineId: () => '',
            applySavedWorkoutOverlays: sessions => sessions, canRender: () => true,
            render, renderState: jest.fn(), renderSyncState: jest.fn() });
        const refreshing = daily.refresh({ uid: 'A' });
        calendarIso = '2026-12-04T12:00:00.000Z';
        const envelope = { sessions: [], latestWorkout: null, complete: false, canFinalize: false,
            durable: false, limited: true, weeklyWindowTruncated: true, storageUnavailable: true,
            fetchedAtIso: nowIso, source: 'firestore-cache', cacheState: 'stale' };
        held.resolve(envelope); await refreshing;
        expect(load.mock.calls[0][0].now.toISOString()).toBe(nowIso);
        expect(weekly.finalize.mock.calls[0][2].toISOString()).toBe(nowIso);
        expect(weekly.selectTarget.mock.calls[0][0].toISOString()).toBe(nowIso);
        expect(render.mock.calls[0][0].fetchResult).toEqual(envelope);
        expect(render.mock.calls[0][0].state.weeklyTargetSessions).toBe(4);
    });

    it('supersedes a delayed Hub request without fetching on queue-only presentation updates', async () => {
        const a = adapters(); const held = defer();
        const load = jest.spyOn(DailyHubSnapshotCache.prototype, 'load').mockImplementation(() => held.promise);
        const weekly = { finalize: jest.fn(async () => {}), selectTarget: jest.fn(), getState: () => ({}) };
        const render = jest.fn(); const renderSyncState = jest.fn();
        const daily = createDailyHubManager({ ...a.config, getOwnerId: () => a.owner.uid, weeklyPreferences: weekly,
            getHistorySessions: () => [], getRoutines: () => [], getSelectedRoutineId: () => '',
            applySavedWorkoutOverlays: sessions => sessions, canRender: () => true,
            render, renderState: jest.fn(), renderSyncState });
        const old = daily.refresh({ uid: 'A' }); daily.invalidateRequest(); daily.refreshSyncState();
        expect(load).toHaveBeenCalledTimes(1); expect(renderSyncState).toHaveBeenCalledTimes(1);
        held.resolve({ sessions: [], complete: true, canFinalize: true, cacheState: 'fresh' }); await old;
        expect(render).not.toHaveBeenCalled(); expect(weekly.finalize).not.toHaveBeenCalled();
    });
});
