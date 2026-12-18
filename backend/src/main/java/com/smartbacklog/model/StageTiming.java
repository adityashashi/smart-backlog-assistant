package com.smartbacklog.model;

/** {@code detail} carries counts only, never content (SDD §11.1). */
public record StageTiming(String stage, long ms, String detail) {

    /** Whole milliseconds since a {@link System#nanoTime()} reading: every stage and model-call duration. */
    public static long millisSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
