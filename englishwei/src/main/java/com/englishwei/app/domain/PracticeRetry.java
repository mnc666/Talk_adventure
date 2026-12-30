package com.englishwei.app.domain;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.ProtocolException;
import javax.net.ssl.SSLException;

/** Scheduling decisions only. The worker checks identity, consent and revision again before I/O. */
public final class PracticeRetry {
    private static final int MAX_FAILURES = 5;
    private static final long MINUTE = 60_000L;

    public enum Reason { QUOTA, OFFLINE, TEMPORARY, MANUAL }

    public final Reason reason;
    public final int failures;
    public final long eligibleAt;

    private PracticeRetry(Reason reason, int failures, long eligibleAt) {
        this.reason = reason;
        this.failures = failures;
        this.eligibleAt = eligibleAt;
    }

    public boolean automatic() {
        return reason != Reason.MANUAL;
    }

    /** status == 0 indicates a local failure. Structured service errors are handled first. */
    public static PracticeRetry failure(long now, int failures, int status, String code,
                                        long retryAt, Throwable problem, boolean offline) {
        int count = Math.max(0, failures);
        // Missing server configuration will not improve by resending the same recording.
        if (status == 503 && "ASSESS_NOT_CONFIGURED".equals(code))
            return new PracticeRetry(Reason.MANUAL, count, 0L);
        if (status == 429 && "DAILY_QUOTA_EXCEEDED".equals(code)) {
            // Missing or stale resetAt must not cause a tight loop, even with a skewed phone clock.
            long at = retryAt > now ? retryAt : now + 15 * MINUTE;
            return new PracticeRetry(Reason.QUOTA, count, at);
        }
        boolean transport = status == 0 && code == null && problem instanceof IOException
                && !(problem instanceof SSLException) && !(problem instanceof FileNotFoundException)
                && !(problem instanceof ProtocolException);
        if (transport && offline) {
            return new PracticeRetry(Reason.OFFLINE, count, now + MINUTE);
        }
        boolean temporary = transport || status == 408 || status == 429 || status == 500
                || status == 502 || status == 503 || status == 504;
        if (!temporary || count >= MAX_FAILURES) return new PracticeRetry(Reason.MANUAL, count, 0L);
        long backoff = 15_000L << count;
        return new PracticeRetry(Reason.TEMPORARY, count + 1, Math.max(now + backoff, retryAt));
    }

    /** Unknown orders are checked conservatively. A pending order never authorizes a new upload. */
    public static long pollAt(long now, long serverAt, boolean unknown) {
        return Math.max(serverAt, now + (unknown ? 5 * MINUTE : 10_000L));
    }

    public static boolean shouldLookUp(String kind, long deadline, int failures) {
        if ("ASR".equals(kind)) return true;
        if (!"ASSESS".equals(kind) && !"TRANSLATE".equals(kind) && !"LINE".equals(kind)) return false;
        return deadline > 0L || failures > 0;
    }

    /** Only an explicit miss from our own lookup route allows posting the original request again. */
    public static boolean maySubmitAfterLookup(int status, String code) {
        return status == 404 && "JOB_NOT_FOUND".equals(code);
    }
}
