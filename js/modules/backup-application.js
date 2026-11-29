import { getCurrentUser } from '../utils/auth-state.js';
import { captureAccountScope, getAccountOwnerId, subscribeAccountSession } from '../utils/account-scope.js';
import { localFirstCache } from '../utils/local-first-cache.js';
import { offlineManager } from '../utils/offline-manager.js';
import { firebaseUsageTracker } from '../utils/firebase-usage-tracker.js';
import { getBackupGeneration, isBackupMutationPending, subscribeBackupChanges } from '../utils/backup-state.js';
import { withCacheMutationLock, cacheOwnerForPrefix } from '../utils/cache-mutation-lock.js';
import { createBackupRepository } from '../utils/backup-repository.js';
import { PortableBackupService } from '../utils/backup-service.js';
import { initBackupExport } from './backup-export-ui.js';

export function initBackupApplication({ projectId, cache = localFirstCache, queue = offlineManager,
    fetchImpl = globalThis.fetch, root = document, downloadFile, pageSize = 100 } = {}) {
    const getOwnerContext = () => {
        const uid = getCurrentUser()?.uid;
        return uid && uid === getAccountOwnerId()
            ? { uid, generation: captureAccountScope(uid, { mutations: false }).generation } : null;
    };
    const getFence = async key => {
        try {
            await cache.initialize();
            const { blocked, stamps } = await cache.readInvalidations(key);
            return JSON.stringify({ blocked, stamps: Object.entries(stamps).sort(([a], [b]) => a.localeCompare(b)) });
        } catch {
            // Raw server reads may still be downloaded without local storage.
            // An unavailable epoch must never authorize a local snapshot write.
            return null;
        }
    };
    // The known read retry changes no persisted domain data. Keep unfamiliar
    // future descriptors conservative rather than silently omitting a write.
    const countPending = uid => queue.pendingOperations.filter(entry => entry.descriptor?.type !== 'routines.fetch'
        && entry.descriptor?.payload?.userId === uid
        && (!entry.ownerId || entry.ownerId === uid)).length;
    const repository = createBackupRepository({ projectId, fetchImpl, pageSize,
        trackRead: (count, label) => firebaseUsageTracker.trackRead(count, label) });
    const service = new PortableBackupService({ repository, getUser: getCurrentUser,
        getAuthGeneration: () => getOwnerContext()?.generation ?? -1,
        getDataGeneration: uid => {
            if (isBackupMutationPending(uid)) {
                const error = new Error('Saved data is changing; prepare a new backup');
                error.code = 'backup/data-changed'; throw error;
            }
            return getBackupGeneration(uid);
        },
        getRevision: () => document.querySelector('meta[name="gym-release-revision"]')?.content || 'unknown',
        getPendingCount: async uid => {
            await queue.restorePersistedQueue();
            return countPending(uid);
        },
        cache: {
            get: (...args) => cache.get(...args), getFence,
            set: (key, value, options) => withCacheMutationLock(cacheOwnerForPrefix(key), async () => {
                if (options.expectedFence === null) throw new Error('Durable local storage unavailable');
                if (await getFence(key) !== options.expectedFence) {
                    const error = new Error('Saved data changed during backup; start again');
                    error.code = 'backup/data-changed'; throw error;
                }
                return cache.set(key, value, options);
            }),
        },
    });
    const ui = initBackupExport({ service, root, getOwnerContext, downloadFile,
        subscribeAuth: subscribeAccountSession,
        subscribeData: listener => {
            const unsubscribe = subscribeBackupChanges(uid => { if (uid === getCurrentUser()?.uid) listener('saved'); });
            let previousUid = getCurrentUser()?.uid;
            let previousCount = countPending(previousUid);
            const unsubscribeQueue = queue.addQueueListener(() => {
                const uid = getCurrentUser()?.uid;
                const count = countPending(uid);
                if (uid === previousUid && count !== previousCount) listener('queue');
                previousUid = uid; previousCount = count;
            });
            return () => { unsubscribe(); unsubscribeQueue?.(); };
        },
    });
    return { ui, service };
}
