import { localFirstCache } from './local-first-cache.js';
import { serializeSessionsForCache, deserializeSessionsFromCache } from './firestore-serialization.js';
import { getWeeklyConsistencyWindowStartDate, WEEKLY_STREAK_LOOKBACK_WEEKS } from './quick-log.js';
import { createSecureId } from './secure-id.js';
import { withCacheMutationLock } from './cache-mutation-lock.js';

export const DAILY_HUB_SNAPSHOT_VERSION = 1;
export const DAILY_HUB_SNAPSHOT_TTL_MS = 30_000;
export const DAILY_HUB_SESSION_LIMIT = 1500;
export const dailyHubSnapshotKey = userId => `daily-hub:${userId}:weekly`;
export const dailyHubGenerationKey = userId => `daily-hub:${userId}:generation:v${DAILY_HUB_SNAPSHOT_VERSION}`;

function dateKey(date) {
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}
function validDateKey(value) {
    if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
    const parsed = new Date(`${value}T12:00:00.000Z`);
    return Number.isFinite(parsed.getTime()) && parsed.toISOString().slice(0, 10) === value;
}
function validIso(value) {
    return typeof value === 'string' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,3})?(?:Z|[+-]\d{2}:\d{2})$/.test(value)
        && validDateKey(value.slice(0, 10)) && Number(value.slice(11, 13)) <= 23 && Number(value.slice(14, 16)) <= 59
        && Number(value.slice(17, 19)) <= 59 && Number.isFinite(Date.parse(value));
}
export function createDailyHubWindow(referenceNow = new Date()) {
    if (!(referenceNow instanceof Date) || !Number.isFinite(referenceNow.getTime())) throw new Error('Daily Hub requires a valid calendar clock');
    return Object.freeze({ referenceDateKey: dateKey(referenceNow),
        windowStartIso: getWeeklyConsistencyWindowStartDate(referenceNow, WEEKLY_STREAK_LOOKBACK_WEEKS).toISOString(),
        lookbackWeeks: WEEKLY_STREAK_LOOKBACK_WEEKS, queryLimit: DAILY_HUB_SESSION_LIMIT });
}
function validWindow(window) {
    if (!window || !validDateKey(window.referenceDateKey) || !validIso(window.windowStartIso)
        || window.lookbackWeeks !== WEEKLY_STREAK_LOOKBACK_WEEKS || window.queryLimit !== DAILY_HUB_SESSION_LIMIT) return false;
    const days = (Date.parse(`${window.referenceDateKey}T12:00:00.000Z`) - Date.parse(window.windowStartIso)) / 86_400_000;
    return days >= 350 && days <= 372;
}
function sameWindow(left, right) {
    return left.referenceDateKey === right.referenceDateKey && left.windowStartIso === right.windowStartIso;
}
function validMarker(value, userId, elapsedMs) {
    return value?.schemaVersion === DAILY_HUB_SNAPSHOT_VERSION && value.ownerId === userId
        && typeof value.token === 'string' && value.token && validIso(value.invalidatedAtIso)
        && Date.parse(value.invalidatedAtIso) <= elapsedMs;
}
function validSession(value, userId) {
    return value && typeof value.id === 'string' && value.id && validIso(value.fechaIso)
        && (value.userId === undefined || value.userId === null || value.userId === userId);
}
export function validateDailyHubSnapshot(snapshot, { userId, window, generationToken, now = new Date(), elapsedMs = now.getTime() }) {
    const invalid = reason => ({ valid: false, state: 'invalid', reason });
    if (!snapshot) return { valid: false, state: 'absent', reason: 'missing' };
    if (snapshot.schemaVersion !== DAILY_HUB_SNAPSHOT_VERSION) return invalid('schema');
    if (snapshot.ownerId !== userId) return invalid('owner');
    if (!generationToken || snapshot.generationToken !== generationToken) return invalid('generation');
    if (!validWindow(snapshot.window) || !validWindow(window)) return invalid('window');
    if (!validIso(snapshot.fetchedAtIso) || Date.parse(snapshot.fetchedAtIso) > elapsedMs
        || snapshot.window.referenceDateKey > dateKey(now)) return invalid('future-or-invalid-clock');
    if (typeof snapshot.complete !== 'boolean' || typeof snapshot.weeklyWindowTruncated !== 'boolean'
        || snapshot.truncated !== snapshot.weeklyWindowTruncated || (snapshot.complete && snapshot.truncated)
        || !Number.isSafeInteger(snapshot.sessionRevision) || snapshot.sessionRevision < 0
        || !['server', 'firestore-cache'].includes(snapshot.source) || (snapshot.complete && snapshot.source !== 'server')) return invalid('completeness');
    if (!Array.isArray(snapshot.sessions) || snapshot.sessions.length > DAILY_HUB_SESSION_LIMIT) return invalid('sessions');
    const ids = new Set();
    for (const session of snapshot.sessions) {
        if (!validSession(session, userId) || ids.has(session.id)) return invalid('session-owner-id-or-date');
        ids.add(session.id);
    }
    if (snapshot.latestWorkout !== null && snapshot.latestWorkout !== undefined
        && (!validSession(snapshot.latestWorkout, userId) || snapshot.sessions.length)) return invalid('latest-workout');
    const fresh = sameWindow(snapshot.window, window) && elapsedMs - Date.parse(snapshot.fetchedAtIso) <= DAILY_HUB_SNAPSHOT_TTL_MS;
    return { valid: true, state: fresh ? 'fresh' : 'stale', reason: fresh ? null : 'expired-or-window-changed' };
}

// All fetch subscribers share account/mutation scope, never presentation IDs.
// LocalFirstCache's verified mutation barriers remain the durable safety boundary.
export class DailyHubSnapshotCache {
    constructor({ cache = localFirstCache, getOwnerId, captureScope, isScopeCurrent,
        clock = () => new Date(), elapsedNow = () => Date.now() } = {}) {
        if (![getOwnerId, captureScope, isScopeCurrent, clock, elapsedNow].every(value => typeof value === 'function')) throw new Error('Daily Hub snapshot cache requires explicit owner/scope/clock adapters');
        Object.assign(this, { cache, getOwnerId, captureScope, isScopeCurrent, clock, elapsedNow });
        this.memory = new Map(); this.inflight = new Map(); this.generations = new Map(); this.windows = new Map();
        this.scopeRevisions = new Map(); this.writeChains = new Map(); this.markers = new Map();
    }
    bump(userId) {
        this.generations.set(userId, (this.generations.get(userId) || 0) + 1);
        this.memory.delete(userId);
    }
    resetRuntime() {
        const memoryOnly = [...this.memory].filter(([_userId, value]) => value.durable === false);
        const unpersistedMarkers = [...this.markers].filter(([_userId, value]) => value.durable === false);
        for (const userId of new Set([...this.generations.keys(), ...this.memory.keys()])) this.bump(userId);
        this.markers.clear(); this.inflight.clear();
        // LocalFirstCache may retain a failed durable write in memory. Keep its
        // known durability status across auth generations so it cannot be
        // relabeled as a saved snapshot when the same UID returns offline.
        for (const [userId, value] of memoryOnly) this.memory.set(userId, value);
        for (const [userId, value] of unpersistedMarkers) this.markers.set(userId, value);
    }
    queueWrite(userId, operation) {
        const writing = (this.writeChains.get(userId) || Promise.resolve()).catch(() => {}).then(operation);
        this.writeChains.set(userId, writing);
        writing.finally(() => { if (this.writeChains.get(userId) === writing) this.writeChains.delete(userId); }).catch(() => {});
        return writing;
    }
    invalidate(userId, { reason = 'session-mutation', durable = true } = {}) {
        if (typeof userId !== 'string' || !userId) throw new Error('Daily Hub invalidation requires an owner UID');
        this.bump(userId); this.markers.delete(userId);
        this.scopeRevisions.set(userId, this.captureScope(userId).revision);
        // The shared publisher already awaits verified preflight/eviction. Its
        // memory hook must not repeat fallible storage after server acceptance.
        if (!durable) return Promise.resolve();
        const marker = { schemaVersion: DAILY_HUB_SNAPSHOT_VERSION, ownerId: userId,
            token: createSecureId('hub'), invalidatedAtIso: new Date(this.elapsedNow()).toISOString(), reason };
        this.markers.set(userId, { value: marker, durable: false });
        return this.queueWrite(userId, () => withCacheMutationLock(`user:${userId}`, async () => {
            // Eviction and its replacement marker are one cross-tab transition.
            // invalidateDurably does not recursively acquire this same lock.
            await this.cache.invalidateDurably(dailyHubSnapshotKey(userId), { exact: true });
            await this.cache.set(dailyHubGenerationKey(userId), marker, { requireDurable: true });
            if (this.markers.get(userId)?.value.token === marker.token) this.markers.set(userId, { value: marker, durable: true });
        }));
    }
    load({ userId, forceRefresh = false, online = true, fetcher, now = this.clock() } = {}) {
        if (typeof userId !== 'string' || !userId) throw new Error('Daily Hub load requires an owner UID');
        const window = createDailyHubWindow(now); const scope = this.captureScope(userId);
        const superseded = () => ({ sessions: [], latestWorkout: null, source: 'superseded', cacheState: 'superseded', complete: false, limited: true, canFinalize: false });
        if (this.getOwnerId() !== userId || !this.isScopeCurrent(scope, this.getOwnerId())) return Promise.resolve(superseded());
        if (this.scopeRevisions.has(userId) && this.scopeRevisions.get(userId) !== scope.revision) this.invalidate(userId, { reason: 'scope-mutation' }).catch(() => {});
        this.scopeRevisions.set(userId, scope.revision);
        const windowKey = JSON.stringify(window);
        if (this.windows.has(userId) && this.windows.get(userId) !== windowKey) this.bump(userId);
        this.windows.set(userId, windowKey);
        const key = JSON.stringify([userId, windowKey, scope, online]); const pending = this.inflight.get(key);
        if (pending?.generation === (this.generations.get(userId) || 0) && (!forceRefresh || pending.forced)) return pending.promise;
        if (forceRefresh) this.bump(userId);
        const generation = this.generations.get(userId) || 0;
        const current = () => this.getOwnerId() === userId && this.isScopeCurrent(scope, this.getOwnerId()) && generation === (this.generations.get(userId) || 0);
        const flight = { generation, forced: forceRefresh };
        flight.promise = Promise.resolve().then(async () => {
            let storageError = null;
            try { await this.writeChains.get(userId); } catch (error) { storageError = error; }
            const read = async (cacheKey, persisted = false) => {
                try {
                    const entry = await this.cache.getEntry(cacheKey, { requireVerified: true });
                    if (!persisted) return entry?.value;
                    // getEntry may return this tab's RAM after another tab wrote
                    // the marker. Generation authority must bypass that RAM.
                    return (await this.cache.getPersistedEntries(cacheKey)).find(item => item.key === cacheKey)?.value;
                } catch (error) { storageError = error; return null; }
            };
            let marker = await read(dailyHubGenerationKey(userId), true);
            if (!current()) return superseded();
            const memoryMarker = this.markers.get(userId);
            let markerWasDurable = validMarker(marker, userId, this.elapsedNow())
                && memoryMarker?.durable !== false && !storageError;
            if (!markerWasDurable) {
                marker = memoryMarker?.durable === false ? memoryMarker.value : marker;
                if (!validMarker(marker, userId, this.elapsedNow())) marker = null;
                if (online) {
                    marker ||= { schemaVersion: DAILY_HUB_SNAPSHOT_VERSION, ownerId: userId, token: createSecureId('hub'), invalidatedAtIso: new Date(this.elapsedNow()).toISOString() };
                    try {
                        await this.queueWrite(userId, () => withCacheMutationLock(`user:${userId}`, async () => {
                            if (!current()) return;
                            const shared = await read(dailyHubGenerationKey(userId), true);
                            if (!current()) return;
                            // Concurrent first loads adopt one shared token. A
                            // failed explicit invalidation must repair its own
                            // newer marker instead of accepting the old one.
                            const repairInvalidation = memoryMarker?.durable === false && memoryMarker.value.reason;
                            if (!repairInvalidation && validMarker(shared, userId, this.elapsedNow())) marker = shared;
                            markerWasDurable = !!await this.cache.set(dailyHubGenerationKey(userId), marker, { ifCurrent: current, requireDurable: true });
                        }));
                    } catch (error) { storageError = error; }
                }
            }
            if (!current()) return superseded();
            if (marker) this.markers.set(userId, { value: marker, durable: markerWasDurable });
            const disk = await read(dailyHubSnapshotKey(userId));
            if (!current()) return superseded();
            const inMemory = this.memory.get(userId);
            const diskIsDurable = !!disk && !(inMemory?.durable === false && inMemory.snapshot === disk);
            // A successful durable eviction must invalidate memory too. Only a
            // known memory-only fetch may legitimately have no durable entry.
            const snapshot = disk || (inMemory?.durable === false ? inMemory.snapshot : null);
            const validity = validateDailyHubSnapshot(snapshot, { userId, window, generationToken: marker?.token, now, elapsedMs: this.elapsedNow() });
            const materialize = (state = validity.state, error = storageError) => validity.valid ? {
                sessions: deserializeSessionsFromCache(snapshot.sessions), latestWorkout: snapshot.latestWorkout ? deserializeSessionsFromCache([snapshot.latestWorkout])[0] : null,
                complete: snapshot.complete, weeklyWindowTruncated: snapshot.truncated, truncated: snapshot.truncated,
                sessionRevision: snapshot.sessionRevision, windowStartIso: snapshot.window.windowStartIso, fetchedAtIso: snapshot.fetchedAtIso,
                source: inMemory?.snapshot === snapshot ? 'memory' : 'durable', cacheState: state, durable: diskIsDurable, storageUnavailable: !diskIsDurable,
                limited: !online || state !== 'fresh' || !snapshot.complete, canFinalize: false, ...(error ? { error } : {}),
            } : { sessions: [], latestWorkout: null, source: 'none', cacheState: validity.state, reason: validity.reason,
                complete: false, limited: true, canFinalize: false, durable: false, ...(error ? { error } : {}) };
            if (!online || (!forceRefresh && validity.state === 'fresh')) return materialize();
            if (typeof fetcher !== 'function') throw new Error('A required Daily Hub refresh needs a fetcher');
            let result;
            try { result = await fetcher({ userId, window, scope, isCurrent: current }); }
            catch (error) { if (!current()) return superseded(); if (validity.valid) return materialize('stale', error); throw error; }
            if (!current()) return superseded();
            if (!Array.isArray(result?.sessions)) throw new Error('Invalid Daily Hub fetch result: sessions');
            const prepared = result.sessions.map(session => session.fecha ? session : { ...session, fecha: session.fechaIso });
            const latest = result.latestWorkout ? (result.latestWorkout.fecha ? result.latestWorkout : { ...result.latestWorkout, fecha: result.latestWorkout.fechaIso }) : null;
            const fresh = { schemaVersion: DAILY_HUB_SNAPSHOT_VERSION, ownerId: userId, generationToken: marker.token,
                window, fetchedAtIso: new Date(this.elapsedNow()).toISOString(), sessions: serializeSessionsForCache(prepared),
                latestWorkout: latest ? serializeSessionsForCache([latest])[0] : null, complete: result.complete,
                weeklyWindowTruncated: result.weeklyWindowTruncated, truncated: result.weeklyWindowTruncated,
                sessionRevision: result.sessionRevision, source: result.source };
            const checked = validateDailyHubSnapshot(fresh, { userId, window, generationToken: marker.token, now, elapsedMs: this.elapsedNow() });
            if (!checked.valid || result.windowStartIso !== window.windowStartIso) throw new Error(`Invalid Daily Hub fetch result: ${checked.reason || 'window'}`);
            let durable = false; let markerChanged = false;
            try {
                await this.queueWrite(userId, async () => {
                    await withCacheMutationLock(`user:${userId}`, async () => {
                        if (!current()) return;
                        const latestMarker = await read(dailyHubGenerationKey(userId), true);
                        if (!current()) return;
                        // Eviction of a previously verified marker is the other
                        // tab's durable mutation fence, not a storage miss that
                        // permits this older request to become authoritative.
                        if (!latestMarker) { markerChanged = markerWasDurable; return; }
                        if (latestMarker.token !== marker.token) { markerChanged = true; return; }
                        durable = !!await this.cache.set(dailyHubSnapshotKey(userId), fresh, { ifCurrent: current, requireDurable: true });
                    });
                    if (!current() && durable) { await this.cache.remove(dailyHubSnapshotKey(userId)); durable = false; }
                });
            } catch (error) { storageError = error; }
            if (!current() || markerChanged) return superseded();
            this.memory.set(userId, { snapshot: fresh, durable });
            return { ...result, sessions: deserializeSessionsFromCache(fresh.sessions), latestWorkout: fresh.latestWorkout ? deserializeSessionsFromCache([fresh.latestWorkout])[0] : null,
                cacheState: 'fresh', fetchedAtIso: fresh.fetchedAtIso, durable, limited: !fresh.complete,
                storageUnavailable: !durable, ...(storageError ? { storageError } : {}),
                // A failed durable fence can hide an older RPC whose receipt
                // is still unknown. Rendering current server data is useful;
                // freezing must wait until that independent proof is settled.
                canFinalize: result.source === 'server' && result.complete && result.canFinalize === true && durable && !storageError };
        }).finally(() => { if (this.inflight.get(key) === flight) this.inflight.delete(key); });
        this.inflight.set(key, flight); return flight.promise;
    }
}
