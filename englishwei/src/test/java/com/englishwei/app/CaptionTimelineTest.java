package com.englishwei.app;

import com.englishwei.app.domain.CaptionTimeline;

public final class CaptionTimelineTest {
    private static void span(CaptionTimeline.Span cue, long start, long end) {
        if (cue == null || cue.startMs != start || cue.endMs != end) throw new AssertionError("Incorrect video time");
    }

    private static void absent(CaptionTimeline.Span cue) {
        if (cue != null) throw new AssertionError("Invalid cue moved the playback clock");
    }

    @org.junit.Test public void usesActualUtteranceAndAudioOffset() {
        CaptionTimeline t = new CaptionTimeline(120_000, 140);
        CaptionTimeline.Span cue = t.append(280,1310," I love coffee. ");
        span(cue,420,1450);
        if (!cue.english.equals("I love coffee.")) throw new AssertionError("Transcript changed");
    }

    @org.junit.Test public void negativeOffsetClipsAtVideoStart() {
        CaptionTimeline t = new CaptionTimeline(8000,-450);
        absent(t.append(100,330,"Early"));
        span(t.append(410,900,"Visible"),0,450);
    }

    @org.junit.Test public void overlappingCuesAreMonotonicButKeepSilences() {
        CaptionTimeline t = new CaptionTimeline(4000,0);
        span(t.append(0,600,"One"),0,600);
        absent(t.append(20,400,"Covered"));
        span(t.append(550,900,"Two"),600,900);
        span(t.append(1900,3000,"Three"),1900,3000);
    }

    @org.junit.Test public void lastCueClipsAtTwoMinutesWithoutExtendingMedia() {
        CaptionTimeline t = new CaptionTimeline(120_000,40);
        span(t.append(119_000,122_000,"Bye"),119_040,120_000);
        absent(t.append(120_000,121_000,"Gone"));
    }

    @org.junit.Test public void invalidRowsDoNotMoveTheClock() {
        CaptionTimeline t = new CaptionTimeline(5000,20);
        absent(t.append(10,4100,"  "));
        absent(t.append(-1,2000,"Invalid"));
        absent(t.append(300,300,"Empty"));
        absent(t.append(0,Long.MAX_VALUE,"Overflow"));
        span(t.append(20,600,"Hello"),40,620);
    }

    @org.junit.Test public void eachVideoHasItsOwnPosition() {
        CaptionTimeline one = new CaptionTimeline(10_000,850);
        CaptionTimeline two = new CaptionTimeline(10_000,0);
        span(one.append(400,800,"First"),1250,1650);
        span(two.append(50,75,"Second"),50,75);
    }
}
