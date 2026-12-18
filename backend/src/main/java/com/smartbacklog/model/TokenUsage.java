package com.smartbacklog.model;

public record TokenUsage(
        long inputTokens, long outputTokens, long cacheCreationInputTokens, long cacheReadInputTokens) {}
