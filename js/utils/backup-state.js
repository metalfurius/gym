// Only generations and owner IDs are published, never queued mutation payloads.
import { logger } from './logger.js';
const revisions = new Map();
const active = new Map();
const listeners = new Set();
export const backupCacheKey = uid => `portable-backup:raw:v1:${uid}`;
export const getBackupGeneration = uid => revisions.get(uid) || 0;
export const isBackupMutationPending = uid => (active.get(uid) || 0) > 0;
export function subscribeBackupChanges(listener) {
    listeners.add(listener);
    return () => listeners.delete(listener);
}
function notify(uid) {
    revisions.set(uid, getBackupGeneration(uid) + 1);
    for (const listener of listeners) {
        try { listener(uid); }
        catch (error) { logger.warn('Could not update backup status:', error); }
    }
}
export function beginBackupMutation(uid) {
    active.set(uid, (active.get(uid) || 0) + 1);
    notify(uid);
    return () => {
        active.set(uid, Math.max(0, (active.get(uid) || 0) - 1));
        notify(uid);
    };
}
