// Compatibility facade: legacy imports retain their exports, wall-clock
// defaults and current-language copy. Pure cores have explicit dependencies.
import { t, getLocale } from '../i18n.js';
import { parseDateCandidate } from './session-calculation-inputs.js';
import { normalizeQuickLogPayload as normalizePayload, buildQuickLogSessionModel as buildModel,
    toDatetimeLocalValue as datetimeLocal } from './quick-log-capture.js';
import { WEEKLY_STREAK_LOOKBACK_WEEKS, getWeekKeyForDate as weekKey, getIsoWeekday as isoWeekday,
    getWeeklyConsistencyWindowStartDate as windowStart, buildWeeklyConsistencyTimeline as timeline,
    computeWeeklyConsistencyMetrics as weeklyMetrics } from './weekly-consistency.js';
import { computeDailyHubState as dailyHubState } from './daily-hub-state.js';

export { QUICK_LOG_DEFAULT_LABEL, QUICK_LOG_DEFAULT_NOTE_TITLE_PREFIX, splitQuickLogNotes } from './quick-log-capture.js';
export { WEEKLY_TARGET_DEFAULT, WEEKLY_TARGET_SESSIONS_DEFAULT, WEEKLY_STREAK_LOOKBACK_WEEKS,
    normalizeWeeklyTargetDays, normalizeWeeklyTargetSessions } from './weekly-consistency.js';
export { getPersistedSessionIdentity } from './session-calculation-inputs.js';

export function normalizeQuickLogDate(value, fallbackDate = new Date()) {
    const parsed = parseDateCandidate(value);
    if (parsed) return parsed;

    const safeFallback = parseDateCandidate(fallbackDate);
    return safeFallback || new Date();
}

export function normalizeQuickLogPayload(input = {}, options = {}) {
    return normalizePayload(input, { ...options,
        now: normalizeQuickLogDate(options.now || new Date(), new Date()),
        defaultLabel: t('quicklog.default_label'),
        noteTitlePrefix: t('quicklog.default_note_prefix'),
    });
}

export function buildQuickLogSessionModel(userId, normalizedPayload, timestampFactory) {
    return buildModel(userId, normalizedPayload, timestampFactory, {
        now: new Date(), defaultLabel: t('quicklog.default_label'),
    });
}

export function getWeekKeyForDate(value) {
    return weekKey(normalizeQuickLogDate(value, new Date()));
}

export function getIsoWeekday(value = new Date()) {
    return isoWeekday(normalizeQuickLogDate(value, new Date()));
}

export function getWeeklyConsistencyWindowStartDate(now = new Date(), lookbackWeeks = WEEKLY_STREAK_LOOKBACK_WEEKS) {
    return windowStart(normalizeQuickLogDate(now, new Date()), lookbackWeeks);
}

export function buildWeeklyConsistencyTimeline(input = {}) {
    return timeline({ ...input, now: normalizeQuickLogDate(input.now, new Date()) });
}

export function computeWeeklyConsistencyMetrics(input = {}) {
    return weeklyMetrics({ ...input, now: normalizeQuickLogDate(input.now, new Date()) });
}

export function computeDailyHubState(input = {}) {
    return dailyHubState({ ...input, now: normalizeQuickLogDate(input.now, new Date()) }, { translate: t, locale: getLocale() });
}

export function toDatetimeLocalValue(value = new Date()) {
    return datetimeLocal(normalizeQuickLogDate(value, new Date()));
}
