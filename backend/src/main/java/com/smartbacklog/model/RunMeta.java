package com.smartbacklog.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * How a result was produced (SDD §4.3). {@code mockFixture} is null in live mode; {@code fixtureKey} is the §7.5 key
 * of this input in both modes, so the CLI records a fixture without re-reading the input; {@code generatedAt} is an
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
        String fixtureKey,
        InputInfo input,
        List<StageTiming> stages,
        String generatedAt) {

    /** The MDC key the web filter and the CLI set, so logs, meta and ProblemDetail share one id (SDD §11.2). */
    public static final String MDC_REQUEST_ID = "requestId";
}
