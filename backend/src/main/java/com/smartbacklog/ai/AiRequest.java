package com.smartbacklog.ai;

/** {@code fixtureKey} is computed by the pipeline (SDD §7.5) and ignored by the live client. */
public record AiRequest(String systemPrompt, String userMessage, String fixtureKey) {}
