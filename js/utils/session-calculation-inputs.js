function normalizeText(value) {
    return (value || '').toString().trim();
}

function isValidDate(value) {
    return value instanceof Date && !Number.isNaN(value.getTime());
}

function parseDateCandidate(value) {
    if (value instanceof Date) {
        return isValidDate(value) ? value : null;
    }

    if (typeof value === 'number' && Number.isFinite(value)) {
        const parsed = new Date(value);
        return isValidDate(parsed) ? parsed : null;
    }

    if (typeof value === 'string') {
        const raw = value.trim();
        if (!raw) return null;

        // datetime-local values are timezone-less; interpret them in local timezone.
        const normalized = raw.includes('T') && raw.length === 16 ? `${raw}:00` : raw;
        const parsed = new Date(normalized);
        return isValidDate(parsed) ? parsed : null;
    }

    if (value && typeof value.toDate === 'function') {
        const parsed = value.toDate();
        return isValidDate(parsed) ? parsed : null;
    }

    return null;
}

// Core calculations never obtain the current time. Compatibility defaults
// belong to quick-log.js; direct callers supply a valid reference/fallback.
export function normalizeCalculationDate(value, fallbackDate) {
    const parsed = parseDateCandidate(value) || parseDateCandidate(fallbackDate);
    if (!parsed) throw new TypeError('A valid explicit calculation date is required');
    return parsed;
}

export function getPersistedSessionIdentity(session = {}, fallbackIndex = 0) {
    const candidate = session?.id ?? session?.sessionId ?? session?.persistedSessionId;
    const normalizedCandidate = normalizeText(candidate);
    return normalizedCandidate ? `persisted:${normalizedCandidate}` : `legacy:${fallbackIndex}`;
}

function dedupePersistedSessions(sessions) {
    const identities = new Set();

    return sessions.filter((session, index) => {
        const identity = getPersistedSessionIdentity(session, index);
        if (identities.has(identity)) {
            return false;
        }

        identities.add(identity);
        return true;
    });
}

function startOfLocalDay(value) {
    const date = normalizeCalculationDate(value);
    return new Date(date.getFullYear(), date.getMonth(), date.getDate());
}

function toLocalDateKey(value) {
    const date = startOfLocalDay(value);
    return [
        date.getFullYear(),
        String(date.getMonth() + 1).padStart(2, '0'),
        String(date.getDate()).padStart(2, '0')
    ].join('-');
}

function getWeekStartMonday(value) {
    const date = startOfLocalDay(value);
    const day = date.getDay(); // Sunday=0, Monday=1, ... Saturday=6
    const offsetToMonday = day === 0 ? 6 : day - 1;
    date.setDate(date.getDate() - offsetToMonday);
    return date;
}

function toWeekKey(value) {
    return toLocalDateKey(getWeekStartMonday(value));
}

function toLocalMonthKey(dateValue) {
    const date = normalizeCalculationDate(dateValue);
    return [
        date.getFullYear(),
        String(date.getMonth() + 1).padStart(2, '0')
    ].join('-');
}

function resolveSessionDate(session = {}) {
    return parseDateCandidate(session.fecha)
        || parseDateCandidate(session.fechaIso)
        || parseDateCandidate(session.quickLog?.createdAtIso)
        || null;
}

export { normalizeText, isValidDate, parseDateCandidate, dedupePersistedSessions, startOfLocalDay,
    toLocalDateKey, getWeekStartMonday, toWeekKey, toLocalMonthKey, resolveSessionDate };
