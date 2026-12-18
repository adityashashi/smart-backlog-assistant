package com.smartbacklog.model;

/** {@code detail} carries counts only, never content (SDD §11.1). */
public record StageTiming(String stage, long ms, String detail) {}
