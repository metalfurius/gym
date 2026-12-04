import { normalizeText, isValidDate, normalizeCalculationDate, dedupePersistedSessions,
    toLocalMonthKey, resolveSessionDate } from './session-calculation-inputs.js';
import { computeWeeklyConsistencyMetrics } from './weekly-consistency.js';

function formatLastWorkoutLabel(lastWorkoutDate, { translate, locale }) {
    if (!isValidDate(lastWorkoutDate)) {
        return translate('dashboard.last_workout_none');
    }

    return lastWorkoutDate.toLocaleString(locale, {
        year: 'numeric',
        month: 'short',
        day: 'numeric',
        hour: '2-digit',
        minute: '2-digit'
    });
}

export function computeDailyHubState(input, presentation) {
    const { translate } = presentation;
    const now = normalizeCalculationDate(input.now);
    const sessions = Array.isArray(input.sessions) ? input.sessions : [];
    const distinctSessions = dedupePersistedSessions(sessions);
    const routines = Array.isArray(input.routines) ? input.routines : [];
    const selectedRoutineId = normalizeText(input.selectedRoutineId);
    const isOnline = input.isOnline !== false;
    const pendingCount = Number.isFinite(Number(input.pendingCount))
        ? Math.max(0, Math.trunc(Number(input.pendingCount)))
        : 0;

    let lastWorkoutDate = null;
    let logsMonthCount = 0;
    const currentMonthKey = toLocalMonthKey(now);

    distinctSessions.forEach((session) => {
        const sessionDate = resolveSessionDate(session);
        if (!sessionDate) return;

        if (toLocalMonthKey(sessionDate) === currentMonthKey) {
            logsMonthCount += 1;
        }

        if (!lastWorkoutDate || sessionDate > lastWorkoutDate) {
            lastWorkoutDate = sessionDate;
        }
    });

    const selectedRoutine = selectedRoutineId
        ? routines.find((routine) => normalizeText(routine?.id) === selectedRoutineId)
        : null;
    const fallbackRoutine = selectedRoutine || routines[0] || null;
    const routineShortcut = normalizeText(fallbackRoutine?.name) || translate('dashboard.routine_none');

    let syncStatus = translate('dashboard.sync_online');
    let syncClass = 'sync-online';
    if (!isOnline && pendingCount > 0) {
        syncStatus = translate('dashboard.sync_offline_queued', { count: pendingCount });
        syncClass = 'sync-offline';
    } else if (!isOnline) {
        syncStatus = translate('dashboard.sync_offline');
        syncClass = 'sync-offline';
    } else if (pendingCount > 0) {
        syncStatus = translate('dashboard.sync_online_queued', { count: pendingCount });
        syncClass = 'sync-queued';
    }

    const weeklyConsistency = computeWeeklyConsistencyMetrics({
        sessions: distinctSessions,
        now,
        weeklyTargetSessions: input.weeklyTargetSessions,
        weeklyTargetDays: input.weeklyTargetDays,
        weeklyTargetBaselineSessions: input.weeklyTargetBaselineSessions,
        weeklyTargetsByWeek: input.weeklyTargetsByWeek,
        weeklyOutcomesByWeek: input.weeklyOutcomesByWeek
    });

    return {
        logsMonthCount,
        // Keep backward compatibility while callers/tests migrate naming.
        logsTodayCount: logsMonthCount,
        lastWorkoutDate,
        lastWorkoutLabel: formatLastWorkoutLabel(lastWorkoutDate, presentation),
        routineShortcut,
        syncStatus,
        syncClass,
        isEmpty: logsMonthCount === 0,
        weeklyTargetSessions: weeklyConsistency.weeklyTargetSessions,
        weeklyProgressSessions: weeklyConsistency.weeklyProgressSessions,
        weeklyTargetDays: weeklyConsistency.weeklyTargetDays,
        weeklyProgressDays: weeklyConsistency.weeklyProgressDays,
        weeklyProgressLabel: weeklyConsistency.weeklyProgressLabel,
        weeklyProgressMet: weeklyConsistency.weeklyProgressMet,
        currentWeeklyStreak: weeklyConsistency.currentWeeklyStreak,
        bestWeeklyStreak: weeklyConsistency.bestWeeklyStreak
    };
}
