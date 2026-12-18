package com.smartbacklog.model;

/**
 * One file in {@code samples/mock-responses/} (SDD §7.5). It lives in {@code model}, not {@code ai}, because the
 * CLI writes it in live mode and {@code cli} may not depend on {@code ai} (SDD §3.3).
 */
public record MockFixture(
        String key,
        String sample,
        String recordedAt,
        String recordedModel,
        String recordedPromptVersion,
        BacklogResult result) {}
