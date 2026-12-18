package com.smartbacklog.ai;

/** The two messages for one call, plus the random tag ids that fence the untrusted inputs (SDD §8.2). */
public record RenderedPrompt(String system, String user, String docTagId, String backlogTagId) {}
