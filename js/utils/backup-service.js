import { BACKUP_COLLECTIONS } from './backup-repository.js';
import { validateEncodedBackupRecord as validateCachedRecord, validateBackupTimestamp } from './backup-codec.js';

export const BACKUP_FORMAT = 'gym-workout-history-backup';
export const BACKUP_SCHEMA_VERSION = 1;
const CACHE_PREFIX = 'portable-backup:raw:v1:';

async function sha256(text) {
    const digest = await globalThis.crypto.subtle.digest('SHA-256', new TextEncoder().encode(text));
    return Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, '0')).join('');
}

function canonical(value) {
    if (Array.isArray(value)) return value.map(canonical);
    if (value && typeof value === 'object') {
        return Object.fromEntries(Object.keys(value).sort().map(key => [key, canonical(value[key])]));
    }
    return value;
}

function compareIds(a, b) {
    return a.id < b.id ? -1 : a.id > b.id ? 1 : 0;
}

function manifestFor(collections) {
    return Object.fromEntries(Object.entries(collections).map(([key, value]) => [key, {
        records: value.records, ...('exists' in value ? { exists: value.exists } : {}),
    }]));
}

function validateLocalCollections(collections) {
    const expected = [...BACKUP_COLLECTIONS, 'user_preferences'];
    if (!collections || typeof collections !== 'object' || Array.isArray(collections)
        || Object.keys(collections).sort().join(',') !== expected.sort().join(',')) throw new Error('Invalid local backup collections');
    for (const [name, collection] of Object.entries(collections)) {
        if (!collection || typeof collection !== 'object' || Array.isArray(collection)
            || !Array.isArray(collection.records) || !Number.isSafeInteger(collection.count)
            || collection.count !== collection.records.length || !Number.isSafeInteger(collection.pages)
            || collection.pages < 1 || collection.reachedEnd !== true) throw new Error('Invalid local backup count or enumeration');
        const allowed = ['count', 'pages', 'reachedEnd', 'records', ...(name === 'user_preferences' ? ['exists'] : [])];
        if (Object.keys(collection).some(key => !allowed.includes(key))) throw new Error('Invalid local backup collection metadata');
        const ids = new Set();
        collection.records.forEach((record, index) => {
            validateCachedRecord(record, `$.collections.${name}.records[${index}]`);
            if (ids.has(record.id)) throw new Error('Invalid local backup duplicate identity');
            ids.add(record.id);
        });
        if (name === 'user_preferences' && (typeof collection.exists !== 'boolean' || collection.pages !== 1
            || collection.count !== Number(collection.exists)
            || (collection.exists && collection.records[0].id !== 'user_preferences'))) {
            throw new Error('Invalid local backup preferences observation');
        }
    }
}

function pendingCount(value) {
    if (!Number.isSafeInteger(value) || value < 0) throw new Error('Invalid owner-scoped pending mutation count');
    return value;
}

export class PortableBackupService {
    constructor({ repository, cache, getUser, getAuthGeneration, getPendingCount = () => 0,
        getRevision = () => 'unknown', getDataGeneration = () => 0, now = Date.now, hash = sha256, maxPasses = 3 }) {
        if (!Number.isInteger(maxPasses) || maxPasses < 2 || maxPasses > 3) throw new Error('Invalid backup verification bound');
        Object.assign(this, { repository, cache, getUser, getAuthGeneration, getPendingCount, getRevision, getDataGeneration, now, hash, maxPasses });
    }

    capture(signal) {
        const user = this.getUser();
        if (!user?.uid || typeof user.uid !== 'string') throw new Error('Sign in before exporting a backup');
        const uid = user.uid;
        const generation = this.getAuthGeneration();
        const dataGeneration = this.getDataGeneration(uid);
        if (!Number.isSafeInteger(dataGeneration) || dataGeneration < 0) throw new Error('Invalid backup data generation');
        if (!Number.isSafeInteger(generation) || generation < 0) throw new Error('Invalid backup account generation');
        const assertCurrent = () => {
            signal?.throwIfAborted();
            if (this.getUser()?.uid !== uid || this.getAuthGeneration() !== generation) {
                throw new Error('Account changed during backup; start again');
            }
            if (this.getDataGeneration(uid) !== dataGeneration) {
                const error = new Error('Saved data changed during backup; start again');
                error.code = 'backup/data-changed'; throw error;
            }
        };
        assertCurrent();
        return { uid, assertCurrent, getIdToken: () => user.getIdToken() };
    }

    async enumerate(scope, pass, { signal, onProgress }) {
        const collections = {};
        for (const name of BACKUP_COLLECTIONS) {
            const records = [];
            const ids = new Set();
            const cursors = new Set();
            let pageToken = '';
            let pages = 0;
            for (;;) {
                scope.assertCurrent();
                const page = await this.repository.listPage(scope, name, { pageToken, signal });
                scope.assertCurrent();
                if (!Array.isArray(page?.records) || typeof page.eof !== 'boolean'
                    || (page.nextPageToken !== null && typeof page.nextPageToken !== 'string')
                    || page.eof !== !page.nextPageToken) throw new Error('Invalid backup page or EOF state');
                pages += 1;
                for (const record of page.records) {
                    validateCachedRecord(record);
                    if (ids.has(record.id)) throw new Error(`Backup enumeration changed or repeated an ID in ${name}; retry`);
                    ids.add(record.id);
                    records.push(record);
                }
                onProgress({ pass, collection: name, pages, count: records.length });
                scope.assertCurrent();
                if (page.eof && !page.nextPageToken) break;
                if (!page.nextPageToken || cursors.has(page.nextPageToken)) throw new Error('Backup cursor did not advance');
                cursors.add(page.nextPageToken);
                pageToken = page.nextPageToken;
            }
            collections[name] = { count: records.length, pages, reachedEnd: true, records: records.sort(compareIds) };
        }
        scope.assertCurrent();
        const preferences = await this.repository.readPreferences(scope, { signal });
        scope.assertCurrent();
        if (typeof preferences?.exists !== 'boolean' || (!preferences.exists && preferences.record)
            || (preferences.exists && preferences.record?.id !== 'user_preferences')) throw new Error('Invalid backup preferences observation');
        if (preferences.exists) validateCachedRecord(preferences.record);
        collections.user_preferences = {
            count: preferences.exists ? 1 : 0, pages: 1, reachedEnd: true,
            exists: preferences.exists, records: preferences.exists ? [preferences.record] : [],
        };
        const fingerprint = await this.hash(JSON.stringify(canonical(manifestFor(collections))));
        scope.assertCurrent();
        return { collections, fingerprint };
    }

    envelope(scope, snapshot, { source, stable, startedAt, completedAt, passes, pendingCount, observations = [] }) {
        return {
            format: BACKUP_FORMAT,
            schemaVersion: BACKUP_SCHEMA_VERSION,
            valueEncoding: 'firestore-rest-v1-decimal-doubles',
            appRevision: this.getRevision(),
            exportedAt: completedAt,
            owner: { uid: scope.uid },
            source,
            complete: source === 'cloud' && stable,
            consistency: {
                method: source === 'cloud' ? 'observed-stable-enumerations' : 'previous-local-observation',
                stable, atomicSnapshot: false, startedAt, completedAt, passes, observations,
                fingerprintSha256: snapshot.fingerprint || null,
            },
            excludedPendingMutations: { count: pendingCount, dataIncluded: false,
                scope: 'current-client-queue-observation', complete: false, observedAt: completedAt },
            collections: Object.fromEntries(Object.entries(snapshot.collections).map(([name, collection]) => [name, {
                ...collection, source, complete: source === 'cloud' && stable && collection.reachedEnd,
                dataAsOf: 'dataAsOf' in snapshot ? snapshot.dataAsOf : completedAt,
            }])),
            warnings: source === 'local-only' ? ['local-only-incomplete']
                : stable ? ['observed-stable-not-atomic'] : ['changed-during-export'],
        };
    }

    async exportCloud({ signal, onProgress = () => {} } = {}) {
        const scope = this.capture(signal);
        const key = `${CACHE_PREFIX}${scope.uid}`;
        const fence = await this.cache.getFence?.(key);
        const checkFence = async () => {
            scope.assertCurrent();
            if (fence !== await this.cache.getFence?.(key)) {
                const error = new Error('Saved data changed during backup; start again');
                error.code = 'backup/data-changed'; throw error;
            }
            scope.assertCurrent();
        };
        await checkFence();
        const startedAt = new Date(this.now()).toISOString();
        let previous = null;
        let snapshot;
        let stable = false;
        let passes = 0;
        const observations = [];
        while (passes < this.maxPasses) {
            passes += 1;
            const passStartedAt = new Date(this.now()).toISOString();
            snapshot = await this.enumerate(scope, passes, { signal, onProgress });
            observations.push({ pass: passes, startedAt: passStartedAt, completedAt: new Date(this.now()).toISOString(),
                fingerprintSha256: snapshot.fingerprint,
                collections: Object.fromEntries(Object.entries(snapshot.collections).map(([name, value]) => [name, {
                    count: value.count, pages: value.pages, reachedEnd: value.reachedEnd,
                    ...('exists' in value ? { exists: value.exists } : {}),
                }])),
            });
            stable = previous?.fingerprint === snapshot.fingerprint;
            if (stable) break;
            previous = snapshot;
        }
        const completedAt = new Date(this.now()).toISOString();
        const pending = pendingCount(await this.getPendingCount(scope.uid));
        await checkFence();
        const result = this.envelope(scope, snapshot, { source: 'cloud', stable, startedAt, completedAt, passes, pendingCount: pending, observations });
        // Keep only explicitly enumerated raw domain data, never the user/token
        // object. A later offline file is always labelled local-only/incomplete.
        try {
            const local = {
                schemaVersion: 1, ownerId: scope.uid, dataAsOf: completedAt,
                collections: snapshot.collections, fingerprint: snapshot.fingerprint,
            };
            local.cacheFingerprint = await this.hash(JSON.stringify(canonical(local)));
            scope.assertCurrent();
            const saved = await this.cache.set(key, local, { requireDurable: true, expectedFence: fence,
                ifCurrent: () => {
                    try { scope.assertCurrent(); return true; }
                    catch { return false; }
                },
            });
            result.localCopySaved = saved !== null;
        } catch (error) {
            if (error.code === 'backup/data-changed') throw error;
            // A storage quota problem must not prevent downloading server data.
            result.localCopySaved = false;
        }
        await checkFence();
        return result;
    }

    async exportLocal({ signal } = {}) {
        const scope = this.capture(signal);
        const completedAt = new Date(this.now()).toISOString();
        const cached = await this.cache.get(`${CACHE_PREFIX}${scope.uid}`, { allowStale: true });
        scope.assertCurrent();
        let snapshot;
        if (cached) {
            if (cached.schemaVersion !== 1 || cached.ownerId !== scope.uid || !cached.collections
                || Object.keys(cached).some(key => !['schemaVersion', 'ownerId', 'dataAsOf', 'collections', 'fingerprint', 'cacheFingerprint'].includes(key))) {
                throw new Error('Invalid local backup snapshot');
            }
            validateBackupTimestamp(cached.dataAsOf, '$.dataAsOf');
            if (new Date(cached.dataAsOf).toISOString() !== cached.dataAsOf || Date.parse(cached.dataAsOf) > this.now()) {
                throw new Error('Invalid local backup future observation date');
            }
            validateLocalCollections(cached.collections);
            const fingerprint = await this.hash(JSON.stringify(canonical(manifestFor(cached.collections))));
            scope.assertCurrent();
            const { cacheFingerprint, ...observation } = cached;
            if (!/^[a-f0-9]{64}$/.test(cached.fingerprint || '') || fingerprint !== cached.fingerprint
                || !/^[a-f0-9]{64}$/.test(cacheFingerprint || '')
                || await this.hash(JSON.stringify(canonical(observation))) !== cacheFingerprint) {
                throw new Error('Invalid local backup fingerprint');
            }
            scope.assertCurrent();
            snapshot = cached;
        } else {
            snapshot = { dataAsOf: null, fingerprint: null, collections: Object.fromEntries(
                [...BACKUP_COLLECTIONS, 'user_preferences'].map(name => [name, {
                    count: 0, pages: 0, reachedEnd: false, records: [], ...
                    (name === 'user_preferences' ? { exists: null } : {}),
                }]),
            ) };
        }
        const pending = pendingCount(await this.getPendingCount(scope.uid));
        scope.assertCurrent();
        return this.envelope(scope, snapshot, { source: 'local-only', stable: false,
            startedAt: snapshot.dataAsOf || null, completedAt, passes: 0, pendingCount: pending });
    }
}
