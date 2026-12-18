package com.smartbacklog.ai;

import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.TokenUsage;

/** {@code mockFixture} is the fixture file name in mock mode and null in live mode. */
public record AiResponse(
        BacklogResult result,
        String model,
        boolean fallbackUsed,
        String stopReason,
        TokenUsage usage,
        String mockFixture,
        String messageId) {}
