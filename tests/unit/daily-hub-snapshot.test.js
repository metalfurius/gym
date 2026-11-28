import { beforeEach, describe, expect, it, jest } from '@jest/globals';
import { DailyHubSnapshotCache, createDailyHubWindow, dailyHubSnapshotKey, dailyHubGenerationKey } from '../../js/utils/daily-hub-snapshot.js';
import { LocalFirstCache } from '../../js/utils/local-first-cache.js';

const initialTime = Date.parse('2026-11-20T12:00:00.000Z');
const deferred = () => {
    let resolve;
    let reject;
    const promise = new Promise((done, fail) => { resolve = done; reject = fail; });
    return { promise, resolve, reject };
};
const session = (id = 'session-1', userId = 'A') => ({
    id, userId, fecha: new Date('2026-11-19T10:00:00.000Z'), nombreEntrenamiento: 'Original',
    ejercicios: [{ nombreEjercicio: 'Pull-up', modoEjecucion: 'unilateral', tipoCarga: 'assisted', sets: [{ peso: -20.5, reps: '8' }] }],
    quickLog: { source: 'quick_log', createdAtIso: '2026-11-19T09:59:00.000Z' }, legacyAlias: 'preserve me',
});

function fixture({ sessions = [session()] } = {}) {
    let time = initialTime;
    let calendarTime = null;
    let owner = 'A';
    let authGeneration = 0;
    const revisions = new Map();
    const storage = () => { const cache = new LocalFirstCache(); cache.indexedDbEnabled = false; return cache; };
    const adapters = {
        clock: () => new Date(calendarTime ?? time), elapsedNow: () => time, getOwnerId: () => owner,
        captureScope: userId => ({ userId, generation: authGeneration, revision: revisions.get(userId) || 0 }),
        isScopeCurrent: scope => scope.userId === owner && scope.generation === authGeneration && scope.revision === (revisions.get(owner) || 0),
    };
    let cache = storage();
    const create = (suppliedCache = storage()) => new DailyHubSnapshotCache({ cache: suppliedCache, ...adapters });
    const helper = create(cache);
    const result = (window, values = sessions) => ({ sessions: values, complete: true, weeklyWindowTruncated: false,
        sessionRevision: 0, source: 'server', canFinalize: true, windowStartIso: window.windowStartIso });
    const fetcher = jest.fn(async ({ window }) => result(window));
    return {
        helper, fetcher, result, get cache() { return cache; },
        load: options => helper.load({ userId: owner, fetcher, ...options }),
        restart: () => { cache = storage(); return create(cache); },
        newTab: () => create(),
        now: () => new Date(time), advance: milliseconds => { time += milliseconds; }, setTime: value => { time = Date.parse(value); },
        setCalendarTime: value => { calendarTime = Date.parse(value); },
        switchOwner: userId => { owner = userId; authGeneration++; },
        invalidateScope: userId => { revisions.set(userId, (revisions.get(userId) || 0) + 1); },
        mutate: userId => { revisions.set(userId, (revisions.get(userId) || 0) + 1); return helper.invalidate(userId); },
    };
}

beforeEach(() => localStorage.clear());

describe('durable owned Daily Hub snapshots', () => {
    it.each([0, 1, 1500])('reuses a valid %i-session snapshot through fresh navigation, including empty results', async count => {
        const f = fixture({ sessions: Array.from({ length: count }, (_, index) => session(`s-${index}`)) });
        expect((await f.load()).canFinalize).toBe(true);
        for (let navigation = 0; navigation < 6; navigation++) {
            const result = await f.load();
            expect(result).toMatchObject({ cacheState: 'fresh', canFinalize: false, limited: false });
            expect(result.sessions).toHaveLength(count);
        }
        expect(f.fetcher).toHaveBeenCalledTimes(1);
    });

    it.each([{ sessions: [] }, { sessions: [session()] }])('restores $sessions from durable storage on an offline cold start without network reads', async ({ sessions }) => {
        const f = fixture({ sessions });
        const original = await f.load();
        f.advance(120_000);
        const restored = await f.restart().load({ userId: 'A', online: false, fetcher: f.fetcher });
        expect(restored).toMatchObject({ cacheState: 'stale', source: 'durable', limited: true, complete: true, canFinalize: false, fetchedAtIso: original.fetchedAtIso });
        expect(restored.sessions).toHaveLength(sessions.length);
        expect(f.fetcher).toHaveBeenCalledTimes(1);
    });

    it('preserves Spanish fields, legacy aliases, execution/load variants and queued original dates', async () => {
        const f = fixture();
        await f.load();
        const restored = await f.restart().load({ userId: 'A', online: false });
        const { fecha, ...fields } = restored.sessions[0];
        const { fecha: originalDate, ...originalFields } = session();
        expect(fields).toEqual(originalFields);
        expect(fecha.toDate()).toEqual(originalDate);
    });

    it('preserves a valid legacy fechaIso when no fecha timestamp exists', async () => {
        const legacy = { ...session(), fecha: undefined, fechaIso: '2026-11-19T10:00:00.000Z' };
        const f = fixture({ sessions: [legacy] });
        await f.load();
        expect((await f.restart().load({ userId: 'A', online: false })).sessions[0].fecha.toDate().toISOString()).toBe(legacy.fechaIso);
    });

    it('stores the latest old workout separately from an empty bounded weekly result, without changing its original DTO', async () => {
        const f = fixture({ sessions: [] });
        const latest = { ...session('older'), fecha: new Date('2024-01-08T10:15:12.123Z'), notas: 'original', id: 'older' };
        f.fetcher.mockImplementation(async ({ window }) => ({ ...f.result(window, []), latestWorkout: latest }));
        const fetched = await f.load();
        const stored = (await f.cache.getEntry(dailyHubSnapshotKey('A'))).value;
        expect(stored.sessions).toEqual([]);
        expect(stored.latestWorkout).toMatchObject({ id: 'older', notas: 'original', fechaIso: '2024-01-08T10:15:12.123Z' });
        const restored = await f.restart().load({ userId: 'A', online: false });
        expect(restored).toMatchObject({ sessions: [], canFinalize: false, fetchedAtIso: fetched.fetchedAtIso });
        expect(restored.latestWorkout.fecha.toDate().toISOString()).toBe('2024-01-08T10:15:12.123Z');
        expect(f.fetcher).toHaveBeenCalledTimes(1);
    });

    it.each([
        value => { value.latestWorkout = { ...value.sessions[0], userId: 'B' }; value.sessions = []; },
        value => { value.latestWorkout = value.sessions[0]; },
    ])('rejects a foreign or ambiguous latest-workout DTO on offline hydration', async corrupt => {
        const f = fixture(); await f.load();
        const stored = (await f.cache.getEntry(dailyHubSnapshotKey('A'))).value;
        corrupt(stored); await f.cache.set(dailyHubSnapshotKey('A'), stored);
        expect(await f.restart().load({ userId: 'A', online: false })).toMatchObject({ cacheState: 'invalid', latestWorkout: null, sessions: [], canFinalize: false });
    });

    it.each([
        ['owner', value => { value.ownerId = 'B'; }],
        ['schema', value => { value.schemaVersion = 99; }],
        ['future clock', value => { value.fetchedAtIso = '2027-01-01T00:00:00.000Z'; }],
        ['invalid date', value => { value.sessions[0].fechaIso = '2026-02-30T10:00:00.000Z'; }],
        ['foreign session', value => { value.sessions[0].userId = 'B'; }],
        ['duplicate identity', value => { value.sessions.push(value.sessions[0]); }],
        ['incompatible window', value => { value.window.lookbackWeeks = 104; }],
        ['inconsistent completeness', value => { value.weeklyWindowTruncated = value.truncated = true; }],
        ['missing completeness', value => { delete value.complete; }],
        ['untrusted complete source', value => { value.source = 'firestore-cache'; }],
    ])('rejects %s during actual durable hydration', async (_label, corrupt) => {
        const f = fixture();
        await f.load();
        const snapshot = JSON.parse(JSON.stringify((await f.cache.getEntry(dailyHubSnapshotKey('A'))).value));
        corrupt(snapshot);
        await f.cache.set(dailyHubSnapshotKey('A'), snapshot);
        const restored = await f.restart().load({ userId: 'A', online: false });
        expect(restored).toMatchObject({ sessions: [], cacheState: 'invalid', limited: true, canFinalize: false });
    });

    it('distinguishes absence from a successful empty durable snapshot', async () => {
        const f = fixture({ sessions: [] });
        expect(await f.load({ online: false })).toMatchObject({ cacheState: 'absent', sessions: [] });
        await f.load();
        expect(await f.restart().load({ userId: 'A', online: false })).toMatchObject({ cacheState: 'fresh', source: 'durable', sessions: [] });
    });

    it('rejects a future-dated durable generation marker rather than treating its snapshot as fresh', async () => {
        const f = fixture(); await f.load();
        const marker = (await f.cache.getEntry(dailyHubGenerationKey('A'))).value;
        await f.cache.set(dailyHubGenerationKey('A'), { ...marker, invalidatedAtIso: '2027-01-01T00:00:00.000Z' });
        expect(await f.restart().load({ userId: 'A', online: false })).toMatchObject({ cacheState: 'invalid', sessions: [] });
    });

    it('preserves truncated/incomplete metadata across restart and never grants finalization to cached data', async () => {
        const f = fixture();
        f.fetcher.mockImplementation(async ({ window }) => ({ ...f.result(window), complete: false, weeklyWindowTruncated: true, canFinalize: false }));
        await f.load();
        const restored = await f.restart().load({ userId: 'A', online: false });
        expect(restored).toMatchObject({ complete: false, weeklyWindowTruncated: true, truncated: true, limited: true, canFinalize: false });
    });

    it('enforces the 1500 stored-session cap instead of normalizing excess data away', async () => {
        const f = fixture({ sessions: Array.from({ length: 1501 }, (_, index) => session(`s-${index}`)) });
        await expect(f.load()).rejects.toThrow('Invalid Daily Hub fetch result');
        expect(await f.cache.getEntry(dailyHubSnapshotKey('A'))).toBeNull();
    });

    it('expires exactly after the preserved 30-second TTL', async () => {
        const f = fixture();
        await f.load(); f.advance(30_000); await f.load();
        expect(f.fetcher).toHaveBeenCalledTimes(1);
        f.advance(1); await f.load();
        expect(f.fetcher).toHaveBeenCalledTimes(2);
    });

    it('refreshes on a changed calendar date even when the cached snapshot is under 30 seconds old', async () => {
        const f = fixture();
        f.setTime('2026-11-20T23:59:58'); await f.load();
        f.advance(5_000); await f.load();
        expect(f.fetcher).toHaveBeenCalledTimes(2);
        expect(f.fetcher.mock.calls[0][0].window.referenceDateKey).not.toBe(f.fetcher.mock.calls[1][0].window.referenceDateKey);
    });

    it('keeps elapsed TTL separate from an injected calendar used for the weekly window', async () => {
        const f = fixture();
        f.setCalendarTime('2025-03-30T12:00:00.000Z');
        const fetched = await f.load();
        expect(fetched.fetchedAtIso).toBe('2026-11-20T12:00:00.000Z');
        await f.load();
        expect(f.fetcher).toHaveBeenCalledTimes(1);
        f.advance(30_001); await f.load();
        expect(f.fetcher).toHaveBeenCalledTimes(2);
        f.setCalendarTime('2025-03-31T00:05:00.000Z'); await f.load();
        expect(f.fetcher).toHaveBeenCalledTimes(3);
    });

    it('reports unavailable persistence, keeps only a memory result, and recovers durable storage on refresh', async () => {
        const f = fixture();
        const actualSetItem = Storage.prototype.setItem;
        const storageFailure = jest.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('quota unavailable'); });
        try {
            const fetched = await f.load();
            expect(fetched).toMatchObject({ durable: false, storageUnavailable: true, cacheState: 'fresh' });
            expect((await f.load())).toMatchObject({ source: 'memory', storageUnavailable: true, canFinalize: false });
            expect(f.fetcher).toHaveBeenCalledTimes(1);
            f.helper.resetRuntime(); f.switchOwner('B');
            expect(await f.load({ online: false })).toMatchObject({ sessions: [], cacheState: 'absent' });
            f.switchOwner('A'); f.helper.resetRuntime();
            expect(await f.load({ online: false })).toMatchObject({ source: 'memory', storageUnavailable: true, durable: false, canFinalize: false });
            expect(await f.restart().load({ userId: 'A', online: false })).toMatchObject({ cacheState: 'absent', sessions: [], canFinalize: false });
            storageFailure.mockImplementation(actualSetItem);
            expect(await f.load({ forceRefresh: true })).toMatchObject({ durable: true, storageUnavailable: false });
            expect(await f.restart().load({ userId: 'A', online: false })).toMatchObject({ source: 'durable', sessions: [expect.objectContaining({ id: 'session-1' })] });
        } finally { storageFailure.mockRestore(); }
    });
});

describe('Daily Hub generations and shared fetch cycles', () => {
    it.each([false, true])('deduplicates concurrent refresh cycles (forced=%s), including a single optional fallback', async forceRefresh => {
        const f = fixture({ sessions: [] });
        const gate = deferred(); let weeklyQueries = 0; let fallbackQueries = 0;
        f.fetcher.mockImplementation(async ({ window }) => { weeklyQueries++; await gate.promise; fallbackQueries++; return f.result(window, []); });
        const reads = Array.from({ length: 5 }, () => f.load({ forceRefresh }));
        await Promise.resolve(); await Promise.resolve();
        gate.resolve();
        expect((await Promise.all(reads)).every(result => result.sessions.length === 0)).toBe(true);
        expect(weeklyQueries).toBe(1); expect(fallbackQueries).toBe(1);
    });

    it('clears failed pending requests so a retry executes one new cycle', async () => {
        const f = fixture();
        f.fetcher.mockRejectedValueOnce(new Error('network unavailable'));
        await expect(f.load()).rejects.toThrow('network unavailable');
        expect((await f.load()).sessions).toHaveLength(1);
        expect(f.fetcher).toHaveBeenCalledTimes(2);
        expect(f.helper.inflight.size).toBe(0);
    });

    it('forced refresh supersedes an older fetch without its late result replacing the newer snapshot', async () => {
        const f = fixture(); const gate = deferred(); const started = deferred();
        f.fetcher.mockImplementationOnce(async ({ window }) => { started.resolve(); await gate.promise; return f.result(window, [session('old')]); });
        const old = f.load(); await started.promise;
        const fresh = await f.load({ forceRefresh: true });
        gate.resolve();
        expect(await old).toMatchObject({ cacheState: 'superseded', sessions: [] });
        expect(fresh.sessions[0].id).toBe('session-1');
        expect((await f.restart().load({ userId: 'A', online: false })).sessions[0].id).toBe('session-1');
    });

    it('mutation invalidation survives restart and prevents an older response from repopulating durable storage', async () => {
        const f = fixture(); const gate = deferred(); const started = deferred();
        await f.load();
        f.fetcher.mockImplementationOnce(async ({ window }) => { started.resolve(); await gate.promise; return f.result(window, [session('deleted')]); });
        const old = f.load({ forceRefresh: true }); await started.promise;
        await f.mutate('A'); gate.resolve();
        expect(await old).toMatchObject({ cacheState: 'superseded' });
        expect(await f.cache.getEntry(dailyHubSnapshotKey('A'))).toBeNull();
        expect((await f.cache.getEntry(dailyHubGenerationKey('A'))).value.reason).toBe('session-mutation');
        expect(await f.restart().load({ userId: 'A', online: false })).toMatchObject({ cacheState: 'absent', sessions: [] });
    });

    it('honors a second cache instance evicting the shared UID prefix while a response is pending', async () => {
        const f = fixture(); await f.load();
        const gate = deferred(); const started = deferred();
        f.fetcher.mockImplementationOnce(async ({ window }) => { started.resolve(); await gate.promise; return f.result(window, [session('deleted-in-other-tab')]); });
        const pending = f.load({ forceRefresh: true }); await started.promise;
        const anotherTab = new LocalFirstCache(); anotherTab.indexedDbEnabled = false;
        await anotherTab.clearByPrefix('daily-hub:A:');
        expect(await anotherTab.getEntry(dailyHubGenerationKey('A'))).toBeNull();
        gate.resolve();
        expect(await pending).toMatchObject({ source: 'superseded', canFinalize: false });
        expect(await f.restart().load({ userId: 'A', online: false })).toMatchObject({ sessions: [], cacheState: 'absent' });
        expect(await f.load()).toMatchObject({ durable: true, source: 'server' });
    });

    it('rejects a verified pending durable mutation barrier even when the stored snapshot still exists', async () => {
        const f = fixture(); await f.load();
        await f.cache.invalidateDurably('daily-hub:A:', { pending: true, mutation: { sessionId: 'pending', kind: 'delete' } });
        const result = await f.restart().load({ userId: 'A', online: false });
        expect(result).toMatchObject({ sessions: [], cacheState: 'absent', canFinalize: false });
        expect(result.error.code).toBe('cache/persistence-unavailable');
    });

    it('renders a server response conservatively while an earlier RPC has no receipt, then recovers only after proof', async () => {
        const f = fixture(); await f.load();
        await expect(f.cache.withSessionMutation('A', async () => { throw new Error('Unknown RPC acknowledgement'); },
            { sessionId: 'unknown-rpc', kind: 'create' })).rejects.toThrow('Unknown RPC');
        const blocked = await f.load({ forceRefresh: true });
        expect(blocked).toMatchObject({ source: 'server', sessions: [expect.objectContaining({ id: 'session-1' })],
            canFinalize: false, durable: false, storageUnavailable: true });
        expect(await f.restart().load({ userId: 'A', online: false })).toMatchObject({ sessions: [], canFinalize: false });
        // The service's callback requires an immutable receipt/tombstone. Here
        // the fixture supplies that proof; mere presence/absence is insufficient.
        await f.cache.recoverSessionInvalidations('A', async mutation => mutation.sessionId === 'unknown-rpc');
        expect(await f.load({ forceRefresh: true })).toMatchObject({ canFinalize: true, durable: true });
    });

    it('does no extra fallible storage in the shared accepted-mutation memory invalidator', async () => {
        const f = fixture(); await f.load();
        const remove = jest.spyOn(f.cache, 'remove').mockRejectedValue(new Error('post-commit storage failed'));
        const set = jest.spyOn(f.cache, 'set').mockRejectedValue(new Error('post-commit storage failed'));
        await expect(f.helper.invalidate('A', { durable: false })).resolves.toBeUndefined();
        expect(remove).not.toHaveBeenCalled(); expect(set).not.toHaveBeenCalled();
    });

    it('rejects cached data immediately after a mutation scope advances, before a durable listener finishes', async () => {
        const f = fixture(); await f.load();
        f.invalidateScope('A');
        await f.load();
        expect(f.fetcher).toHaveBeenCalledTimes(2);
        expect((await f.cache.getEntry(dailyHubGenerationKey('A'))).value.reason).toBe('scope-mutation');
    });

    it('serializes an already-started disk write before durable invalidation and deletion', async () => {
        const f = fixture(); const gate = deferred(); const started = deferred();
        const actualSet = f.cache.set.bind(f.cache);
        f.cache.set = async (key, value, options) => {
            if (key === dailyHubSnapshotKey('A')) { started.resolve(); await gate.promise; }
            return actualSet(key, value, options);
        };
        const loading = f.load(); await started.promise;
        const invalidating = f.mutate('A'); gate.resolve();
        await invalidating;
        expect(await loading).toMatchObject({ cacheState: 'superseded' });
        expect(await f.restart().load({ userId: 'A', online: false })).toMatchObject({ cacheState: 'absent' });
    });

    it('rejects an A→B→A result captured in the earlier auth generation', async () => {
        const f = fixture(); const gate = deferred(); const started = deferred();
        f.fetcher.mockImplementationOnce(async ({ window }) => { started.resolve(); await gate.promise; return f.result(window); });
        const reading = f.load(); await started.promise;
        f.switchOwner('B'); f.switchOwner('A'); gate.resolve();
        expect(await reading).toMatchObject({ cacheState: 'superseded', sessions: [] });
        expect(await f.cache.getEntry(dailyHubSnapshotKey('A'))).toBeNull();
    });

    it('does not leak another owner during offline navigation', async () => {
        const f = fixture(); await f.load(); f.switchOwner('B');
        expect(await f.load({ online: false })).toMatchObject({ cacheState: 'absent', sessions: [] });
        expect(await f.helper.load({ userId: 'A', online: false })).toMatchObject({ cacheState: 'superseded', sessions: [] });
    });

    it('retains an honest stale snapshot after refresh failure and refreshes it once on reconnect', async () => {
        const f = fixture(); const original = await f.load(); f.advance(31_000);
        f.fetcher.mockRejectedValueOnce(new Error('offline'));
        expect(await f.load()).toMatchObject({ cacheState: 'stale', limited: true, fetchedAtIso: original.fetchedAtIso, canFinalize: false });
        expect((await f.load()).cacheState).toBe('fresh');
        expect(f.fetcher).toHaveBeenCalledTimes(3);
    });

    it('requires explicit owner adapters and a valid calendar reference', () => {
        expect(() => new DailyHubSnapshotCache()).toThrow('explicit owner');
        expect(() => createDailyHubWindow(new Date('invalid'))).toThrow('calendar clock');
    });
});
