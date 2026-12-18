package com.smartbacklog.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * How a result was produced (SDD §4.3). {@code mockFixture} is null in live mode; {@code generatedAt} is an
 * ISO-8601 UTC instant.
 */
public record RunMeta(
        String requestId,
        String mode,
        String model,
        boolean fallbackUsed,
        String promptVersion,
        String effort,
        String stopReason,
        TokenUsage usage,
        BigDecimal estimatedCostUsd,
        long latencyMs,
        long aiLatencyMs,
        String mockFixture,
        InputInfo input,
        List<StageTiming> stages,
        String generatedAt) {}
