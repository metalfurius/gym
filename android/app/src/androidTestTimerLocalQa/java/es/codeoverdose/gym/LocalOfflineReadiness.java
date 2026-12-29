package es.codeoverdose.gym;

/** Pure local-fixture readiness, never included in an ordinary app variant.
 * A sampled stability window does not prove uninterrupted radio isolation. */
final class LocalOfflineReadiness {
    static final String WIFI_SCRIPT = "cmd wifi status && printf 'GYM_WIFI_STATUS_OK\\n'\n";
    private static final long DEADLINE_MS = 30_000L;
    private static final long STABLE_MS = 500L;
    private final long deadline;
    private long previous;
    private long stableSince = -1L;

    LocalOfflineReadiness(long started) {
        if (started < 0L || started > Long.MAX_VALUE - DEADLINE_MS) {
            throw new IllegalStateException("Invalid local readiness clock");
        }
        deadline = started + DEADLINE_MS;
        previous = started;
    }

    // AOSP disabled status has exactly two lines. The shell adds its final
    // marker only after a successful command; EOF alone cannot establish it.
    // Normalize line endings only. Unknown/OEM/error/partial output is not proof.
    static boolean wifiDisabled(String status) {
        if (status == null) return false;
        String[] lines = status.split("\\r?\\n", -1);
        return lines.length == 4 && lines[0].equals("Wifi is disabled")
                && (lines[1].equals("Wifi scanning is always available")
                    || lines[1].equals("Wifi scanning is only available when wifi is enabled"))
                && lines[2].equals("GYM_WIFI_STATUS_OK") && lines[3].isEmpty();
    }

    void checkBeforeRead(long now) {
        if (now < previous || now >= deadline) {
            throw new IllegalStateException("Local offline readiness deadline or clock");
        }
    }

    boolean observe(long readStarted, long observed, boolean airplane,
                    boolean wifiDisabled, boolean networkAbsent) {
        checkBeforeRead(readStarted);
        if (observed < readStarted || observed >= deadline) {
            throw new IllegalStateException("Local offline readiness deadline or clock");
        }
        previous = observed;
        if (!airplane || !wifiDisabled || !networkAbsent) {
            stableSince = -1L;
            return false;
        }
        if (stableSince < 0L) stableSince = observed;
        return observed - stableSince >= STABLE_MS;
    }

    long remainingMs(long now) {
        checkBeforeRead(now);
        return deadline - now;
    }

    long sleepMs(long now) {
        return Math.min(100L, remainingMs(now));
    }
}
