import { collection, Timestamp, query, orderBy, where, limit, getDoc, getDocs } from 'https://www.gstatic.com/firebasejs/11.6.1/firebase-firestore.js';
import { DailyHubSnapshotCache, DAILY_HUB_SESSION_LIMIT } from '../utils/daily-hub-snapshot.js';
import { sessionRevisionRef } from '../utils/session-store.js';
import { verifyAccountSyncProtocol } from '../utils/sync-protocol.js';
import { computeDailyHubState } from '../utils/quick-log.js';

// Repository/snapshot ownership and presentation generations live together.
// DOM writes remain in the supplied adapters; no module imports app.js.
export function createDailyHubManager({ db, getUser, getOwnerId, captureScope, isScopeCurrent,
    calendarNow, elapsedNow, cache, queue, trackRead, logger, getHistorySessions, getRoutines,
    getSelectedRoutineId, weeklyPreferences, applySavedWorkoutOverlays,
    canRender, render, renderState, renderSyncState, renderCompleteness } = {}) {
    const snapshotCache = new DailyHubSnapshotCache({ getOwnerId, cache,
        captureScope, isScopeCurrent, clock: calendarNow, elapsedNow });
    let dailyHubRequestId = 0;

    async function fetchRecentSessionsForDailyHub(user, options = {}) {
        const scope = options.scope || captureScope(user?.uid);
        const history = () => isScopeCurrent(scope, getUser()?.uid) ? getHistorySessions() : [];
        const incomplete = () => {
            const sessions = history();
            return { sessions, latestWorkout: null, complete: false, limited: true, canFinalize: false,
                source: sessions.length ? 'available-history' : 'none', cacheState: 'absent', weeklyWindowTruncated: true };
        };
        if (!user) return incomplete();
        try {
            const result = await snapshotCache.load({ userId: user.uid, forceRefresh: options.forceRefresh === true,
                now: options.now || calendarNow(), online: queue.checkOnline(), fetcher: fetchDailyHubSessionsFromServer });
            if (['absent', 'invalid'].includes(result.cacheState) && !result.sessions.length && !result.latestWorkout) {
                const sessions = history();
                return { ...result, sessions, source: sessions.length ? 'available-history' : result.source };
            }
            return { ...result, sessions: result.sessions.length ? result.sessions : result.latestWorkout ? [result.latestWorkout] : [] };
        } catch (error) {
            if (isScopeCurrent(scope, getUser()?.uid)) logger.warn('Could not refresh daily hub sessions:', error);
            return incomplete();
        }
    }

    async function fetchDailyHubSessionsFromServer({ userId, window, isCurrent }) {
        const stale = () => ({ sessions: [], latestWorkout: null, complete: false, source: 'superseded' });
        const authoritative = snapshot => snapshot.metadata?.fromCache !== true && snapshot.metadata?.hasPendingWrites !== true;
        if (!isCurrent()) return stale();
        renderCompleteness(false, getUser());
        const protocolProof = await verifyAccountSyncProtocol(db, userId);
        if (!isCurrent()) return stale();
        const revisionBefore = await getDoc(sessionRevisionRef(db, userId));
        trackRead(1, 'dashboard.dailyHubRevision');
        if (!isCurrent()) return stale();
        const sessionsRef = collection(db, 'users', userId, 'sesiones_entrenamiento');
        const snapshot = await getDocs(query(sessionsRef,
            where('fecha', '>=', Timestamp.fromDate(new Date(window.windowStartIso))), orderBy('fecha', 'desc'), limit(DAILY_HUB_SESSION_LIMIT + 1)));
        // A delivered response incurred reads even if its subscriber was superseded.
        trackRead(snapshot.docs.length || 1, 'dashboard.dailyHub');
        if (!isCurrent()) return stale();
        const truncated = snapshot.docs.length > DAILY_HUB_SESSION_LIMIT;
        const sessions = snapshot.docs.slice(0, DAILY_HUB_SESSION_LIMIT).map(item => ({ ...item.data(), id: item.id }));
        let latestWorkout = null; let latestAuthoritative = true;
        if (!sessions.length) {
            const latest = await getDocs(query(sessionsRef, orderBy('fecha', 'desc'), limit(1)));
            trackRead(latest.docs.length || 1, 'dashboard.dailyHubLatestWorkout');
            if (!isCurrent()) return stale();
            latestAuthoritative = authoritative(latest);
            latestWorkout = latest.docs[0] ? { ...latest.docs[0].data(), id: latest.docs[0].id } : null;
        }
        const revisionAfter = await getDoc(sessionRevisionRef(db, userId));
        trackRead(1, 'dashboard.dailyHubRevision');
        if (!isCurrent()) return stale();
        const revision = revisionAfter.data()?.revision;
        const complete = !!protocolProof && !truncated && latestAuthoritative && Number.isSafeInteger(revision) && revision >= 0
            && revisionBefore.exists() && revision === revisionBefore.data()?.revision && authoritative(snapshot)
            && authoritative(revisionBefore) && authoritative(revisionAfter);
        const server = authoritative(snapshot) && latestAuthoritative && authoritative(revisionBefore) && authoritative(revisionAfter);
        return { sessions, latestWorkout, complete, weeklyWindowTruncated: truncated,
            sessionRevision: Number.isSafeInteger(revision) && revision >= 0 ? revision : 0,
            windowStartIso: window.windowStartIso, source: server ? 'server' : 'firestore-cache', protocolProof,
            canFinalize: complete && queue.checkOnline() };
    }

    async function refresh(user, options = {}) {
        const request = ++dailyHubRequestId;
        const scope = user ? captureScope(user.uid) : null;
        const isCurrent = () => request === dailyHubRequestId && (user
            ? isScopeCurrent(scope, getUser()?.uid) : !getUser());
        if (!isCurrent()) return;
        if (!canRender()) return;
        const now = options.now instanceof Date ? new Date(options.now) : calendarNow();
        const fetchResult = user ? await fetchRecentSessionsForDailyHub(user, { ...options, now, scope, isCurrent })
            : { sessions: [], complete: true };
        if (!isCurrent()) return;
        await weeklyPreferences.finalize(user, fetchResult, now, isCurrent, options);
        if (!isCurrent()) return;
        weeklyPreferences.selectTarget(now);
        const { weeklyTargetDays, weeklyTargetsByWeek, weeklyOutcomesByWeek,
            weeklyTargetBaselineSessions } = weeklyPreferences.getState();
        const state = computeDailyHubState({ sessions: applySavedWorkoutOverlays(fetchResult.sessions, user?.uid), routines: getRoutines(),
            selectedRoutineId: getSelectedRoutineId(), now,
            weeklyTargetBaselineSessions,
            weeklyTargetSessions: weeklyTargetDays, weeklyTargetDays, weeklyTargetsByWeek, weeklyOutcomesByWeek,
            isOnline: queue.checkOnline(), pendingCount: queue.getPendingCount() });
        render({ state, fetchResult, user });
    }

    function invalidateRequest() { ++dailyHubRequestId; }

    function invalidateSession(userId) {
        snapshotCache.invalidate(userId, { durable: false });
        if (getUser()?.uid === userId) invalidateRequest();
    }

    function resetRuntime() {
        invalidateRequest();
        snapshotCache.resetRuntime();
    }

    function renderEmpty() {
        const { weeklyTargetDays, weeklyTargetsByWeek, weeklyOutcomesByWeek } = weeklyPreferences.getState();
        renderState(computeDailyHubState({ sessions: [], routines: [], now: calendarNow(),
            weeklyTargetDays, weeklyTargetsByWeek, weeklyOutcomesByWeek, isOnline: queue.checkOnline(),
            pendingCount: queue.getPendingCount() }));
    }

    function refreshSyncState() {
        renderSyncState(computeDailyHubState({ sessions: [], now: calendarNow(),
            isOnline: queue.checkOnline(), pendingCount: queue.getPendingCount() }));
    }

    return Object.freeze({ refresh, invalidateRequest, invalidateSession, resetRuntime,
        renderEmpty, refreshSyncState });
}
