package com.englishwei.app.domain;

/** Place provider cues on the actual video clock, trimming only where the media or a prior cue ends. */
public final class CaptionTimeline {
    private final long durationMs;
    private final long offsetMs;
    private long previousEndMs;

    public CaptionTimeline(long durationMs, long offsetMs) {
        if (durationMs <= 0L) throw new IllegalArgumentException("Missing video duration");
        this.durationMs = durationMs;
        this.offsetMs = offsetMs;
    }

    public static final class Span {
        public final long startMs;
        public final long endMs;
        public final String english;

        private Span(long startMs, long endMs, String english) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.english = english;
        }
    }

    public Span append(long rawStart, long rawEnd, String english) {
        if (rawStart < 0 || rawEnd <= rawStart || english == null || english.trim().isEmpty()) return null;
        if (offsetMs > 0 && rawEnd > Long.MAX_VALUE - offsetMs) return null;
        long start = Math.max(previousEndMs, rawStart + offsetMs);
        long end = Math.min(durationMs, rawEnd + offsetMs);
        if (end <= start) return null;
        previousEndMs = end;
        return new Span(start, end, english.trim());
    }
}
