import { normalizeCalculationDate, dedupePersistedSessions, getPersistedSessionIdentity,
    startOfLocalDay, toLocalDateKey, getWeekStartMonday, toWeekKey, resolveSessionDate } from './session-calculation-inputs.js';

export const WEEKLY_TARGET_DEFAULT = 3;
// Keep the legacy target names while the dashboard now counts persisted
// sessions instead of distinct calendar days.
export const WEEKLY_TARGET_SESSIONS_DEFAULT = WEEKLY_TARGET_DEFAULT;
export const WEEKLY_STREAK_LOOKBACK_WEEKS = 52;
const WEEKLY_TARGET_MIN = 1;
const WEEKLY_TARGET_MAX = 7;

function clampWeeklyTargetDays(value) {
    return Math.min(WEEKLY_TARGET_MAX, Math.max(WEEKLY_TARGET_MIN, value));
}

function normalizeLookbackWeeks(value, fallback = WEEKLY_STREAK_LOOKBACK_WEEKS) {
    const parsed = Number.parseInt(value, 10);
    if (!Number.isInteger(parsed) || parsed < 1) {
        return fallback;
    }

    return parsed;
}

export function normalizeWeeklyTargetDays(value, fallback = WEEKLY_TARGET_DEFAULT) {
    const parsed = Number.parseInt(value, 10);
    if (!Number.isInteger(parsed)) {
        return clampWeeklyTargetDays(fallback);
    }

    return clampWeeklyTargetDays(parsed);
}

export function normalizeWeeklyTargetSessions(value, fallback = WEEKLY_TARGET_SESSIONS_DEFAULT) {
    return normalizeWeeklyTargetDays(value, fallback);
}

function normalizeWeeklyTargetsByWeek(value) {
    if (!value || typeof value !== 'object') {
        return {};
    }

    const normalized = {};
    Object.entries(value).forEach(([weekKey, record]) => {
        if (typeof weekKey !== 'string' || !weekKey.trim()) return;
        if (!record || typeof record !== 'object') return;

        const targetSessions = normalizeWeeklyTargetSessions(
            record.targetSessions ?? record.targetDays,
            WEEKLY_TARGET_SESSIONS_DEFAULT
        );
        const savesUsedRaw = Number.parseInt(record.savesUsed, 10);
        const savesUsed = Number.isInteger(savesUsedRaw)
            ? Math.max(0, savesUsedRaw)
            : 0;

        normalized[weekKey] = {
            targetSessions,
            // Keep the legacy field available to older readers and writers.
            targetDays: targetSessions,
            savesUsed
        };
    });

    return normalized;
}

function normalizeWeeklyOutcomesByWeek(value) {
    if (!value || typeof value !== 'object') {
        return {};
    }

    const normalized = {};
    Object.entries(value).forEach(([weekKey, record]) => {
        if (typeof weekKey !== 'string' || !weekKey.trim()) return;
        if (!record || typeof record !== 'object') return;

        const sessionCountRaw = Number.parseInt(
            record.sessionCount ?? record.activeSessions ?? record.activeDays,
            10
        );
        const sessionCount = Number.isInteger(sessionCountRaw)
            ? Math.max(0, sessionCountRaw)
            : null;
        const activeDaysRaw = Number.parseInt(record.activeDays, 10);
        const activeDays = Number.isInteger(activeDaysRaw)
            ? Math.max(0, activeDaysRaw)
            : sessionCount;
        if (sessionCount === null || activeDays === null || typeof record.met !== 'boolean') {
            return;
        }

        normalized[weekKey] = {
            sessionCount,
            activeSessions: sessionCount,
            activeDays,
            met: record.met === true
        };
    });

    return normalized;
}

function resolveBaselineWeeklyTarget({ normalizedWeeklyTargetsByWeek, windowStartKey, baselineTargetSessions }) {
    const historicalTargets = Object.entries(normalizedWeeklyTargetsByWeek)
        .filter(([weekKey]) => weekKey < windowStartKey)
        .sort(([weekKeyA], [weekKeyB]) => weekKeyA.localeCompare(weekKeyB));

    if (historicalTargets.length === 0) {
        const target = normalizeWeeklyTargetSessions(baselineTargetSessions, WEEKLY_TARGET_SESSIONS_DEFAULT);
        return {
            targetSessions: target,
            targetDays: target,
            hasTargetRecord: baselineTargetSessions !== undefined
        };
    }

    const [, latestRecord] = historicalTargets[historicalTargets.length - 1];
    const targetSessions = normalizeWeeklyTargetSessions(
        latestRecord?.targetSessions ?? latestRecord?.targetDays,
        WEEKLY_TARGET_SESSIONS_DEFAULT
    );
    return {
        targetSessions,
        targetDays: targetSessions,
        hasTargetRecord: true
    };
}

export function getWeekKeyForDate(value) {
    return toWeekKey(value);
}

export function getIsoWeekday(value) {
    const date = normalizeCalculationDate(value);
    const day = date.getDay();
    return day === 0 ? 7 : day;
}

export function getWeeklyConsistencyWindowStartDate(now, lookbackWeeks = WEEKLY_STREAK_LOOKBACK_WEEKS) {
    const resolvedNow = normalizeCalculationDate(now);
    const resolvedLookbackWeeks = normalizeLookbackWeeks(lookbackWeeks);
    const currentWeekStart = getWeekStartMonday(resolvedNow);
    const windowStart = new Date(currentWeekStart);
    windowStart.setDate(windowStart.getDate() - ((resolvedLookbackWeeks - 1) * 7));
    return windowStart;
}

export function buildWeeklyConsistencyTimeline(input = {}) {
    const now = normalizeCalculationDate(input.now);
    const sessions = Array.isArray(input.sessions) ? input.sessions : [];
    const lookbackWeeks = normalizeLookbackWeeks(input.lookbackWeeks);
    const currentWeekStart = getWeekStartMonday(now);
    const currentWeekKey = toWeekKey(currentWeekStart);
    const windowStart = getWeeklyConsistencyWindowStartDate(now, lookbackWeeks);
    const windowStartKey = toWeekKey(windowStart);
    const todayLocal = startOfLocalDay(now);
    const normalizedWeeklyTargetsByWeek = normalizeWeeklyTargetsByWeek(input.weeklyTargetsByWeek);
    const normalizedWeeklyOutcomesByWeek = normalizeWeeklyOutcomesByWeek(input.weeklyOutcomesByWeek);

    const activeDaysByWeek = new Map();
    const sessionsByWeek = new Map();
    const distinctSessions = dedupePersistedSessions(sessions);
    distinctSessions.forEach((session, sessionIndex) => {
        const sessionDate = resolveSessionDate(session);
        if (!sessionDate) return;

        const sessionDay = startOfLocalDay(sessionDate);
        if (sessionDay < windowStart || sessionDay > todayLocal) return;

        const weekKey = toWeekKey(sessionDay);
        let daySet = activeDaysByWeek.get(weekKey);
        if (!daySet) {
            daySet = new Set();
            activeDaysByWeek.set(weekKey, daySet);
        }

        daySet.add(toLocalDateKey(sessionDay));

        let sessionSet = sessionsByWeek.get(weekKey);
        if (!sessionSet) {
            sessionSet = new Set();
            sessionsByWeek.set(weekKey, sessionSet);
        }

        sessionSet.add(getPersistedSessionIdentity(session, sessionIndex));
    });

    const baselineWeeklyTarget = resolveBaselineWeeklyTarget({
        normalizedWeeklyTargetsByWeek,
        windowStartKey,
        baselineTargetSessions: input.weeklyTargetBaselineSessions,
    });
    let effectiveTargetSessions = baselineWeeklyTarget.targetSessions;
    let hasResolvedWeeklyTargetRecord = baselineWeeklyTarget.hasTargetRecord;
    const currentFallbackTargetSessions = normalizeWeeklyTargetSessions(
        input.weeklyTargetSessions ?? input.weeklyTargetDays,
        WEEKLY_TARGET_SESSIONS_DEFAULT
    );

    const timeline = [];
    for (let index = 0; index < lookbackWeeks; index += 1) {
        const weekStart = new Date(windowStart);
        weekStart.setDate(windowStart.getDate() + (index * 7));
        const weekKey = toWeekKey(weekStart);
        const isCurrentWeek = weekKey === currentWeekKey;
        const weekTargetRecord = normalizedWeeklyTargetsByWeek[weekKey];
        if (weekTargetRecord?.targetSessions !== undefined) {
            effectiveTargetSessions = normalizeWeeklyTargetSessions(
                weekTargetRecord.targetSessions,
                effectiveTargetSessions
            );
            hasResolvedWeeklyTargetRecord = true;
        } else if (isCurrentWeek && !hasResolvedWeeklyTargetRecord) {
            effectiveTargetSessions = currentFallbackTargetSessions;
        }

        const frozenOutcome = !isCurrentWeek ? normalizedWeeklyOutcomesByWeek[weekKey] : null;
        const activeDays = frozenOutcome
            ? Math.max(0, frozenOutcome.activeDays)
            : (activeDaysByWeek.get(weekKey)?.size || 0);
        const sessionCount = frozenOutcome
            ? Math.max(0, frozenOutcome.sessionCount)
            : (sessionsByWeek.get(weekKey)?.size || 0);
        const met = frozenOutcome
            ? frozenOutcome.met === true
            : sessionCount >= effectiveTargetSessions;

        timeline.push({
            weekKey,
            weekStart,
            isCurrentWeek,
            targetSessions: effectiveTargetSessions,
            // Preserve the legacy field for callers and stored outcomes.
            targetDays: effectiveTargetSessions,
            sessionCount,
            activeSessions: sessionCount,
            activeDays,
            met,
            isFrozen: !!frozenOutcome,
            savesUsed: weekTargetRecord?.savesUsed || 0
        });
    }

    return {
        timeline,
        currentWeekKey,
        windowStart
    };
}

export function computeWeeklyConsistencyMetrics(input = {}) {
    const timelineResult = buildWeeklyConsistencyTimeline(input);
    const qualifiedWeeks = timelineResult.timeline.map((entry) => entry.met === true);
    const currentWeekEntry = timelineResult.timeline.find((entry) => entry.isCurrentWeek)
        || timelineResult.timeline[timelineResult.timeline.length - 1]
        || {
            targetSessions: normalizeWeeklyTargetSessions(
                input.weeklyTargetSessions ?? input.weeklyTargetDays,
                WEEKLY_TARGET_SESSIONS_DEFAULT
            ),
            targetDays: normalizeWeeklyTargetSessions(
                input.weeklyTargetSessions ?? input.weeklyTargetDays,
                WEEKLY_TARGET_SESSIONS_DEFAULT
            ),
            sessionCount: 0,
            activeSessions: 0,
            activeDays: 0,
            met: false
        };

    let bestWeeklyStreak = 0;
    let runningStreak = 0;
    qualifiedWeeks.forEach((qualified) => {
        if (!qualified) {
            runningStreak = 0;
            return;
        }

        runningStreak += 1;
        if (runningStreak > bestWeeklyStreak) {
            bestWeeklyStreak = runningStreak;
        }
    });

    let currentStreakIndex = timelineResult.timeline.length - 1;
    const trailingWeek = timelineResult.timeline[currentStreakIndex];
    if (trailingWeek?.isCurrentWeek && trailingWeek.met !== true) {
        currentStreakIndex -= 1;
    }

    let currentWeeklyStreak = 0;
    for (let index = currentStreakIndex; index >= 0; index -= 1) {
        if (timelineResult.timeline[index]?.met !== true) {
            break;
        }

        currentWeeklyStreak += 1;
    }

    const weeklyProgressSessions = currentWeekEntry.sessionCount ?? currentWeekEntry.activeSessions ?? 0;
    const weeklyTargetSessions = normalizeWeeklyTargetSessions(
        currentWeekEntry.targetSessions ?? currentWeekEntry.targetDays,
        input.weeklyTargetSessions ?? input.weeklyTargetDays ?? WEEKLY_TARGET_SESSIONS_DEFAULT
    );

    return {
        weeklyTargetSessions,
        weeklyProgressSessions,
        weeklyProgressLabel: `${weeklyProgressSessions}/${weeklyTargetSessions}`,
        weeklyProgressMet: weeklyProgressSessions >= weeklyTargetSessions,
        // Legacy aliases retain the old property names while carrying the
        // new session-count semantics.
        weeklyTargetDays: weeklyTargetSessions,
        weeklyProgressDays: weeklyProgressSessions,
        currentWeeklyStreak,
        bestWeeklyStreak
    };
}
