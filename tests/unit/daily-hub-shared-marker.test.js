import { afterEach, beforeEach, describe, expect, it, jest } from '@jest/globals';
import { LocalFirstCache } from '../../js/utils/local-first-cache.js';
import { DailyHubSnapshotCache, dailyHubGenerationKey, dailyHubSnapshotKey } from '../../js/utils/daily-hub-snapshot.js';

const owner = 'shared-marker-owner';
const now = Date.parse('2026-11-20T12:00:00.000Z');
const deferred = () => {
    let resolve;
    const promise = new Promise(done => { resolve = done; });
    return { promise, resolve };
};
const storage = () => {
    const cache = new LocalFirstCache(); cache.indexedDbEnabled = false;
    return cache;
};
const adapters = revision => ({ getOwnerId: () => owner,
    captureScope: () => ({ userId: owner, generation: 1, revision: revision.value }),
    isScopeCurrent: scope => scope.revision === revision.value, clock: () => new Date(now), elapsedNow: () => now });
const response = window => ({ sessions: [{ id: 'shared-session', userId: owner, fecha: new Date(now - 60_000) }],
    latestWorkout: null, complete: true, canFinalize: true, weeklyWindowTruncated: false,
    sessionRevision: 1, source: 'server', windowStartIso: window.windowStartIso });

beforeEach(() => localStorage.clear());
afterEach(() => jest.restoreAllMocks());

describe('Daily Hub durable generation across independent cache instances', () => {
    it('retains an offline-readable snapshot when two first loads finish in reverse order', async () => {
        const revision = { value: 0 };
        const caches = [storage(), storage()];
        const helpers = caches.map(cache => new DailyHubSnapshotCache({ cache, ...adapters(revision) }));
        const started = [deferred(), deferred()]; const release = [deferred(), deferred()];
        const requests = helpers.map((helper, index) => helper.load({ userId: owner,
            fetcher: async ({ window }) => { started[index].resolve(); await release[index].promise; return response(window); } }));
        await Promise.all(started.map(item => item.promise));
        release[1].resolve(); const second = await requests[1];
        release[0].resolve(); const first = await requests[0];
        expect(first.durable).toBe(true); expect(second.durable).toBe(true);
        const freshStorage = storage();
        const marker = (await freshStorage.getEntry(dailyHubGenerationKey(owner))).value;
        const snapshot = (await freshStorage.getEntry(dailyHubSnapshotKey(owner))).value;
        expect(snapshot.generationToken).toBe(marker.token);
        const cold = new DailyHubSnapshotCache({ cache: storage(), ...adapters(revision) });
        expect(await cold.load({ userId: owner, online: false })).toMatchObject({
            sessions: [expect.objectContaining({ id: 'shared-session' })], canFinalize: false });
    });

    it('repairs the persisted marker after a failed invalidation write before claiming durable recovery', async () => {
        const revision = { value: 0 };
        const helper = new DailyHubSnapshotCache({ cache: storage(), ...adapters(revision) });
        const fetcher = async ({ window }) => response(window);
        await helper.load({ userId: owner, fetcher }); revision.value++;
        const actual = Storage.prototype.setItem;
        const fault = jest.spyOn(Storage.prototype, 'setItem').mockImplementation(function (key, value) {
            if (key === 'gym-tracker-local-cache:' + dailyHubGenerationKey(owner)) throw new Error('Generation persistence unavailable');
            return Reflect.apply(actual, this, [key, value]);
        });
        await expect(helper.invalidate(owner)).rejects.toThrow(); fault.mockRestore();
        expect(await helper.load({ userId: owner, fetcher })).toMatchObject({ durable: true });
        const cold = new DailyHubSnapshotCache({ cache: storage(), ...adapters(revision) });
        expect(await cold.load({ userId: owner, online: false })).toMatchObject({
            sessions: [expect.objectContaining({ id: 'shared-session' })], canFinalize: false });
    });
});
