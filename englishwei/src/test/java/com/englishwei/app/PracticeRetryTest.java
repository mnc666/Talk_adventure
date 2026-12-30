package com.englishwei.app;

import com.englishwei.app.domain.PracticeRetry;
import com.englishwei.app.domain.PracticeRetry.Reason;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.ProtocolException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import javax.net.ssl.SSLHandshakeException;

public final class PracticeRetryTest {
    private static final long NOW = 1_800_000_000_000L;

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static PracticeRetry server(int failures, int status, String code, long at) {
        return PracticeRetry.failure(NOW, failures, status, code, at, new IOException(code), false);
    }

    @org.junit.Test public void missingAssessmentSetupDoesNotRetryTheRecording() {
        for (int failures : new int[]{0, 2, 5}) {
            PracticeRetry paused = server(failures, 503, "ASSESS_NOT_CONFIGURED", NOW + 60000);
            check(paused.reason == Reason.MANUAL && !paused.automatic());
            check(paused.failures == failures && paused.eligibleAt == 0L);
        }
        check(server(0, 503, "SERVICE_UNAVAILABLE", NOW + 60000).automatic());
        check(!PracticeRetry.maySubmitAfterLookup(503, "ASSESS_NOT_CONFIGURED"));
        check(PracticeRetry.shouldLookUp("ASSESS", NOW, 0));
    }

    @org.junit.Test public void quotaKeepsFailuresAndUsesTheServerDeadline() {
        long midnight = NOW + 81_000_000L;
        PracticeRetry r = server(5, 429, "DAILY_QUOTA_EXCEEDED", midnight);
        check(r.reason == Reason.QUOTA && r.automatic() && r.failures == 5 && r.eligibleAt == midnight);
    }

    @org.junit.Test public void staleQuotaTimeDoesNotSpin() {
        for (long reset : new long[]{0L, NOW, NOW - 1000}) {
            PracticeRetry r = server(2, 429, "DAILY_QUOTA_EXCEEDED", reset);
            check(r.eligibleAt == NOW + 900_000L && r.failures == 2);
        }
    }

    @org.junit.Test public void restoredConnectionDoesNotLoseTheBudget() {
        PracticeRetry r = PracticeRetry.failure(NOW, 4, 0, null, 0, new UnknownHostException(), true);
        check(r.reason == Reason.OFFLINE && r.failures == 4 && r.eligibleAt == NOW + 60_000L);
        PracticeRetry next = PracticeRetry.failure(r.eligibleAt, r.failures, 0, null, 0, new SocketTimeoutException(), false);
        check(next.reason == Reason.TEMPORARY && next.failures == 5);
    }

    @org.junit.Test public void onlineTimeoutStopsAfterFiveRetries() {
        for (int i = 0; i < 6; i++) {
            PracticeRetry r = PracticeRetry.failure(NOW, i, 0, null, 0, new SocketTimeoutException(), false);
            if (i < 5) check(r.automatic() && r.eligibleAt == NOW + (15_000L << i) && r.failures == i + 1);
            else check(!r.automatic() && r.failures == 5 && r.eligibleAt == 0);
        }
    }

    @org.junit.Test public void limitAndTemporaryFailuresRespectRetryAfter() {
        for (int status : new int[]{408,429,500,502,503,504}) {
            PracticeRetry r = server(2,status,"SERVICE_UNAVAILABLE",NOW + 70_000L);
            check(r.eligibleAt == NOW + 70_000L && r.failures == 3);
            check(server(2,status,"SERVICE_UNAVAILABLE",NOW + 1000L).eligibleAt == NOW + 60_000L);
        }
    }

    @org.junit.Test public void certificateAndLocalFileErrorsNeedUserAction() {
        for (Throwable e : new Throwable[]{new SSLHandshakeException("certificate"),
                new FileNotFoundException(), new ProtocolException(), new IllegalArgumentException()}) {
            check(!PracticeRetry.failure(NOW, 0, 0, null, 0, e, true).automatic());
        }
    }

    @org.junit.Test public void credentialsAndInvalidInputsNeverBecomeOfflineWork() {
        for (int status : new int[]{400,401,403,404,409,410,415,422}) {
            check(!PracticeRetry.failure(NOW, 0, status, "BAD_INPUT", 0L, new IOException(), true).automatic());
        }
        check(!PracticeRetry.failure(NOW,0,0,"SESSION_REQUIRED",0,new IOException(),true).automatic());
    }

    @org.junit.Test public void retriedMediaAndTextLookUpTheOriginalJob() {
        for (String kind : new String[]{"ASSESS","LINE","TRANSLATE"}) {
            check(!PracticeRetry.shouldLookUp(kind,0,0));
            check(PracticeRetry.shouldLookUp(kind,NOW,0));
            check(PracticeRetry.shouldLookUp(kind,0,1));
        }
        check(PracticeRetry.shouldLookUp("ASR",0,0));
        check(!PracticeRetry.shouldLookUp("REVOKE",NOW,4));
        check(!PracticeRetry.shouldLookUp("VISION",NOW,4));
    }

    @org.junit.Test public void onlyConfirmedJobMissCanLeadToResubmission() {
        check(PracticeRetry.maySubmitAfterLookup(404,"JOB_NOT_FOUND"));
        check(!PracticeRetry.maySubmitAfterLookup(404,""));
        check(!PracticeRetry.maySubmitAfterLookup(404,"CONSENT_REVOKED"));
        check(!PracticeRetry.maySubmitAfterLookup(503,"JOB_NOT_FOUND"));
        check(!PracticeRetry.maySubmitAfterLookup(410,"RESULT_EXPIRED"));
    }

    @org.junit.Test public void ambiguousOrdersPollSlowlyAndRespectLaterServerTimes() {
        check(PracticeRetry.pollAt(NOW, NOW - 1L,true) == NOW + 300_000L);
        check(PracticeRetry.pollAt(NOW,0L,false) == NOW + 10_000L);
        check(PracticeRetry.pollAt(NOW,NOW + 900_000L,true) == NOW + 900_000L);
    }
}
