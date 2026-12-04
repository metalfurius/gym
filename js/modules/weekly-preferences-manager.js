import { doc, getDoc } from 'https://www.gstatic.com/firebasejs/11.6.1/firebase-firestore.js';
import {
    normalizeWeeklyTargets as normalizeWeeklyTargetsByWeekState,
    normalizeWeeklyState, createWeeklyTargetOperation, applyOptimisticWeeklyTarget,
    persistWeeklyTargetOperation, persistWeeklyOutcomes, resolveWeeklyTargetForWeek,
} from '../utils/weekly-preferences.js';
import { buildWeeklyConsistencyTimeline, getWeekKeyForDate, normalizeWeeklyTargetSessions,
    WEEKLY_STREAK_LOOKBACK_WEEKS, WEEKLY_TARGET_DEFAULT } from '../utils/quick-log.js';

const USER_PREFERENCES_CACHE_TTL_MS = 10 * 60 * 1000;

// One factory owns all mutable preference state. Creating it performs no RPC,
// reads or queue replay; initialize explicitly after the Hub adapter is ready.
export function createWeeklyPreferencesManager({ db, getUser, captureScope, isScopeCurrent,
    cache, queue, calendarNow, elapsedNow, trackRead, logger, toast, t,
    renderControl, renderConflicts, showSaving, hideSaving, hasPendingEdits,
    refreshDailyHub, invalidateDailyHub } = {}) {
    let weeklyTargetDays = WEEKLY_TARGET_DEFAULT;
    let weeklyTargetsByWeek = {};
    let weeklyOutcomesByWeek = {};
    let weeklyTargetCacheUserId = null;
    let weeklyTargetLastFetchTimestamp = 0;
    let weeklyPreferenceState = {};
    let weeklyPreferenceRequestId = 0;
    let initialized = false;

    function getUserPreferencesDocRef(userId) {
        return doc(db, 'users', userId, 'app_data', 'user_preferences');
    }

    function getUserPreferencesCacheKey(userId) {
        return `user-preferences:${userId}`;
    }

    function weeklyState() {
        return { ...weeklyPreferenceState, weeklyTargetDays, weeklyTargetSessions: weeklyTargetDays,
            weeklyTargetsByWeek, weeklyOutcomesByWeek };
    }

    function applyWeeklyTargetState(state = {}) {
        const normalized = normalizeWeeklyState(state);
        weeklyPreferenceState = normalized;
        weeklyTargetsByWeek = normalized.weeklyTargetsByWeek;
        weeklyOutcomesByWeek = normalized.weeklyOutcomesByWeek;
        weeklyTargetDays = resolveWeeklyTargetForWeek(normalized, getCurrentWeekKey(calendarNow()));
        weeklyTargetLastFetchTimestamp = elapsedNow();
        renderControl(weeklyTargetDays);
        updateConflictNotice();
    }

    function overlayQueuedWeeklyTargets(state, excludeOperationId = null) {
        let next = state;
        for (const entry of queue.getOrderedPendingOperations()) {
            const payload = entry.descriptor?.payload;
            if (!['conflict', 'blocked', 'quarantined', 'unowned'].includes(entry.status) && entry.descriptor?.type === 'preferences.saveWeeklyTarget'
                && payload?.userId === getUser()?.uid && payload.weekKey && payload.weekRecord
                && payload.operationId !== excludeOperationId
                && (next.weeklyTargetsByWeek?.[payload.weekKey]?.revision || 0) <= (payload.baseRevision ?? -1)) {
                next = applyOptimisticWeeklyTarget(payload, next);
            }
        }
        return next;
    }

    function getCurrentWeekKey(now = calendarNow()) { return getWeekKeyForDate(now); }

    async function cacheWeeklyTargetState(userId, state = {}, updatedAtIso = state.updatedAtIso, ifCurrent = null) {
        await cache.set(getUserPreferencesCacheKey(userId), {
            ...normalizeWeeklyState(state), ownerId: userId,
            ...(updatedAtIso ? { updatedAtIso } : {}),
        }, { metadata: { source: 'preferences', ownerId: userId }, ...(ifCurrent ? { ifCurrent } : {}) });
    }

    async function readWeeklyTargetStateFromCache(userId) {
        try {
            const entry = await cache.getEntry(getUserPreferencesCacheKey(userId));
            const value = entry?.value;
            if (!value || (value.ownerId && value.ownerId !== userId)) return null;
            return normalizeWeeklyState(value);
        } catch (error) {
            logger.warn('Could not read cached weekly target:', error);
            return null;
        }
    }

    async function persistWeeklyTargetPreference(userId, payload) {
        const scope = captureScope(userId, { mutations: false });
        const isCurrent = () => isScopeCurrent(scope, getUser()?.uid);
        try {
            const result = await persistWeeklyTargetOperation(db, payload);
            try {
                if (isCurrent() && (result.state.preferencesRevision || 0) >= (weeklyPreferenceState.preferencesRevision || 0)) {
                    const next = overlayQueuedWeeklyTargets(result.state, payload.operationId);
                    applyWeeklyTargetState(next); weeklyTargetCacheUserId = userId;
                    await cacheWeeklyTargetState(userId, next, next.updatedAtIso, isCurrent);
                }
            } catch (error) { logger.warn('Weekly target accepted; presentation refresh deferred:', error); }
            return result;
        } catch (error) {
            if (error.code === 'sync/conflict' && isCurrent()) {
                if ((error.result.state.preferencesRevision || 0) >= (weeklyPreferenceState.preferencesRevision || 0)) {
                    try { await cacheWeeklyTargetState(userId, error.result.state, error.result.state.updatedAtIso, isCurrent); }
                    catch (cacheError) { logger.warn('Could not cache acknowledged conflict state:', cacheError); }
                    if (isCurrent()) { applyWeeklyTargetState(error.result.state); weeklyTargetCacheUserId = userId; }
                }
                toast.warning(t('settings.weekly_goal_conflict'));
            }
            throw error;
        }
    }

    async function fetchWeeklyTargetPreference(user, options = {}) {
        const request = ++weeklyPreferenceRequestId;
        if (!user) {
            applyWeeklyTargetState({}); weeklyTargetCacheUserId = null; weeklyTargetLastFetchTimestamp = 0;
            return weeklyTargetDays;
        }
        const scope = captureScope(user.uid);
        const isCurrent = () => request === weeklyPreferenceRequestId && isScopeCurrent(scope, getUser()?.uid);
        if (!isCurrent()) return WEEKLY_TARGET_DEFAULT;
        if (weeklyTargetCacheUserId !== user.uid) {
            applyWeeklyTargetState({}); weeklyTargetCacheUserId = user.uid; weeklyTargetLastFetchTimestamp = 0;
        }
        try { await queue.restorePersistedQueue?.(); }
        catch (error) {
            if (isCurrent()) logger.warn('Could not verify queued weekly targets:', error);
            return weeklyTargetDays;
        }
        if (!isCurrent()) return WEEKLY_TARGET_DEFAULT;
        if (!options.forceRefresh && weeklyTargetLastFetchTimestamp > 0
            && elapsedNow() - weeklyTargetLastFetchTimestamp <= USER_PREFERENCES_CACHE_TTL_MS) {
            const fetchedAt = weeklyTargetLastFetchTimestamp;
            applyWeeklyTargetState(overlayQueuedWeeklyTargets(weeklyState()));
            weeklyTargetLastFetchTimestamp = fetchedAt;
            return weeklyTargetDays;
        }
        const cached = await readWeeklyTargetStateFromCache(user.uid);
        if (!isCurrent()) return WEEKLY_TARGET_DEFAULT;
        if (!queue.checkOnline()) {
            applyWeeklyTargetState(overlayQueuedWeeklyTargets(cached || weeklyState()));
            return weeklyTargetDays;
        }
        try {
            const snapshot = await getDoc(getUserPreferencesDocRef(user.uid));
            if (!isCurrent()) return WEEKLY_TARGET_DEFAULT;
            trackRead(snapshot.exists() ? 1 : 0, 'preferences.weeklyTarget.read');
            let next = normalizeWeeklyState(snapshot.exists() ? snapshot.data() : {});
            await queue.restorePersistedQueue?.();
            if (!isCurrent()) return WEEKLY_TARGET_DEFAULT;
            next = overlayQueuedWeeklyTargets(next);
            if (isCurrent()) applyWeeklyTargetState(next);
            try { await cacheWeeklyTargetState(user.uid, next, next.updatedAtIso, isCurrent); }
            catch (error) { logger.warn('Weekly target loaded; advisory cache refresh deferred:', error); }
        } catch (error) {
            if (!isCurrent()) return WEEKLY_TARGET_DEFAULT;
            logger.warn('Could not load weekly target preference:', error);
            if (cached) applyWeeklyTargetState(overlayQueuedWeeklyTargets(cached));
        }
        return weeklyTargetDays;
    }

    async function saveWeeklyTargetPreference(targetDaysValue, options = {}) {
        const user = getUser();
        if (!user) { toast.error(t('settings.weekly_goal_requires_login')); return { ok: false, reason: 'unauthenticated' }; }
        const scope = captureScope(user.uid, { mutations: false });
        const isCurrent = () => isScopeCurrent(scope, getUser()?.uid);
        ++weeklyPreferenceRequestId;
        invalidateDailyHub();
        const now = calendarNow();
        const weekKey = getCurrentWeekKey(now);
        const target = normalizeWeeklyTargetSessions(targetDaysValue, WEEKLY_TARGET_DEFAULT);
        const triggerButton = options.triggerButton || null;
        let queueId = null; let intentCommitted = false; let accepted = false;
        showSaving(triggerButton, t('common.saving'));
        try {
            // The journal is authoritative for local intent; the preferences cache
            // is advisory and may have failed independently after a committed save.
            await queue.restorePersistedQueue?.();
            if (!isCurrent()) return { ok: false, reason: 'owner-changed' };
            const base = overlayQueuedWeeklyTargets(weeklyState());
            const payload = createWeeklyTargetOperation(user.uid, weekKey, target, base.weeklyTargetsByWeek[weekKey], now.toISOString());
            const next = applyOptimisticWeeklyTarget(payload, base);
            const descriptor = { type: 'preferences.saveWeeklyTarget', payload,
                observedWeeklyConflictIds: queue.getObservedWeeklyConflictIds(user.uid, weekKey) };
            // Persist the immutable intent before acknowledging an offline save or
            // starting a network request. An ambiguous commit is safe to replay.
            queueId = queue.queueOperation(null, t('settings.weekly_goal_save_offline'), { descriptor });
            queue.executingIds.add(queueId);
            await queue.persistQueue?.();
            intentCommitted = true;
            if (!isCurrent()) return { ok: true, queued: true };
            applyWeeklyTargetState(next); weeklyTargetCacheUserId = user.uid;
            await cacheWeeklyTargetState(user.uid, next, payload.updatedAtIso, isCurrent);
            if (!queue.checkOnline() || !queue.canExecuteOperation(queueId)) {
                await refreshDailyHub(user);
                if (isCurrent()) toast.info(t('settings.weekly_goal_saved_queued'));
                return { ok: true, queued: true };
            }
            try {
                await persistWeeklyTargetPreference(user.uid, payload);
                accepted = true;
                await queue.acknowledgeOperation?.(queueId);
                updateConflictNotice();
            } catch (error) {
                if (error.code === 'sync/conflict') {
                    await queue.markConflict?.(queueId, error);
                    updateConflictNotice();
                    if (isCurrent()) await refreshDailyHub(user);
                    return { ok: false, reason: 'conflict' };
                }
                // A rejection belongs to this dispatch. Another client may already
                // have applied the same operation; retain it for receipt replay and
                // atomic acknowledgement of its observed conflicts.
                return { ok: true, queued: true };
            }
            if (isCurrent()) {
                await refreshDailyHub(user);
                if (isCurrent()) toast.success(t('settings.weekly_goal_saved'));
            }
            return { ok: true, queued: false };
        } catch (error) {
            if (accepted || (queueId && (intentCommitted || queue.unknownIds.has(queueId)))) {
                if (isCurrent()) logger.warn('Weekly target retained; presentation/acknowledgement deferred:', error);
                return { ok: true, queued: !accepted };
            }
            if (isCurrent()) { logger.error('Error saving weekly target preference:', error); toast.error(t('settings.weekly_goal_save_error')); }
            return { ok: false, reason: 'error', error };
        } finally {
            if (queueId) queue.executingIds.delete(queueId);
            if (isCurrent()) hideSaving(triggerButton);
        }
    }

    async function finalizePastWeeklyOutcomes(user, fetchResult, now, isCurrent) {
        if (!user || !fetchResult.canFinalize || !fetchResult.sessions.length || !queue.checkOnline() || !isCurrent()) return;
        const expectedTargets = normalizeWeeklyTargetsByWeekState(weeklyTargetsByWeek);
        const targetForReferenceWeek = resolveWeeklyTargetForWeek(weeklyPreferenceState, getCurrentWeekKey(now));
        const timelineResult = buildWeeklyConsistencyTimeline({ sessions: fetchResult.sessions, now,
            weeklyTargetDays: targetForReferenceWeek, weeklyTargetBaselineSessions: weeklyPreferenceState.weeklyTargetBaselineSessions,
            weeklyTargetsByWeek: expectedTargets, weeklyOutcomesByWeek, lookbackWeeks: WEEKLY_STREAK_LOOKBACK_WEEKS });
        const outcomes = {};
        timelineResult.timeline.forEach(entry => {
            if (!entry.isCurrentWeek && !entry.isFrozen) { outcomes[entry.weekKey] = {
                targetSessions: entry.targetSessions, targetDays: entry.targetSessions,
                sessionCount: entry.sessionCount, activeSessions: entry.sessionCount, activeDays: entry.activeDays,
                met: entry.met, lockedAtIso: now.toISOString(),
            }; }
        });
        if (!Object.keys(outcomes).length || !isCurrent()) return;
        const result = await persistWeeklyOutcomes(db, user.uid, outcomes, expectedTargets,
            { complete: true, nowIso: now.toISOString(), sessionRevision: fetchResult.sessionRevision, protocolProof: fetchResult.protocolProof });
        if (!isCurrent() || !result?.changed) return;
        const next = overlayQueuedWeeklyTargets(result.state);
        await cacheWeeklyTargetState(user.uid, next, next.updatedAtIso, isCurrent);
        if (isCurrent()) applyWeeklyTargetState(next);
    }

    async function finalize(user, fetchResult, now, isCurrent, options = {}) {
        if (user && weeklyTargetCacheUserId === user.uid && weeklyTargetLastFetchTimestamp > 0
            && !options.skipOutcomeFinalization && !hasPendingEdits(user.uid)) {
            try { await finalizePastWeeklyOutcomes(user, fetchResult, now, isCurrent); }
            catch (error) {
                if (error.code !== 'sync/retry-exhausted' || options.propagateRetryExhaustion || !isCurrent()) throw error;
                // Legacy descriptors carry recompute intent, never stale outcomes.
                const alreadyQueued = queue.pendingOperations.some(entry => entry.descriptor?.type === 'preferences.syncWeeklyState'
                    && entry.descriptor.payload?.userId === user.uid);
                if (!alreadyQueued) {
                    queue.queueOperation(null, t('offline.queued_when_online'), {
                        descriptor: { type: 'preferences.syncWeeklyState', payload: { userId: user.uid } },
                    });
                }
                await queue.persistQueue();
            }
        }
    }

    function updateConflictNotice() {
        renderConflicts(queue.getConflictCount?.() || 0);
    }

    function selectTarget(now) {
        weeklyTargetDays = resolveWeeklyTargetForWeek(weeklyPreferenceState, getCurrentWeekKey(now));
        renderControl(weeklyTargetDays);
        return weeklyTargetDays;
    }

    function resetRuntime() {
        ++weeklyPreferenceRequestId;
        weeklyPreferenceState = {}; weeklyTargetCacheUserId = null; weeklyTargetLastFetchTimestamp = 0;
        weeklyTargetsByWeek = {}; weeklyOutcomesByWeek = {}; weeklyTargetDays = WEEKLY_TARGET_DEFAULT;
    }

    function initialize() {
        if (initialized) return;
        initialized = true;
        queue.registerOperationHandler('preferences.saveWeeklyTarget', async payload => {
            if (!payload?.userId) throw new Error('Invalid queued weekly target payload');
            if (getUser()?.uid !== payload.userId) {
                const error = new Error('Weekly target owner is not signed in'); error.code = 'sync/owner-changed'; throw error;
            }
            // Old descriptors retain their original timestamp and get a stable receipt
            // ID; unknown bases conflict instead of trusting device wall clocks.
            const normalized = payload.weekKey && payload.weekRecord ? payload : {
                ...payload, weekKey: getCurrentWeekKey(new Date(payload.updatedAtIso)),
                weekRecord: { targetDays: payload.weeklyTargetDays, savesUsed: 1, updatedAtIso: payload.updatedAtIso },
            };
            await persistWeeklyTargetPreference(payload.userId, normalized);
            if (getUser()?.uid === payload.userId) await refreshDailyHub(getUser());
        });

        queue.registerOperationHandler('preferences.syncWeeklyState', async payload => {
            if (getUser()?.uid !== payload?.userId) {
                const error = new Error('Weekly state owner is not signed in'); error.code = 'sync/owner-changed'; throw error;
            }
            // Legacy derived snapshots have no completeness/revision proof. They are
            // intentionally recomputed from a fresh bounded query, never copied over a
            // newer target or frozen outcome. The original target timestamps survive.
            await fetchWeeklyTargetPreference(getUser(), { forceRefresh: true });
            await refreshDailyHub(getUser(), { forceRefresh: true, propagateRetryExhaustion: true });
        });
    }

    return Object.freeze({ initialize, resetRuntime, getState: weeklyState,
        getTarget: () => weeklyTargetDays, selectTarget, updateConflictNotice,
        fetch: fetchWeeklyTargetPreference, save: saveWeeklyTargetPreference, finalize });
}
