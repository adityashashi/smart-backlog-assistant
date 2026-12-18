package com.smartbacklog.pipeline;

/**
 * One analysis request, the same for upload, paste, sample and CLI (SDD §5.2), so the pipeline and the fixture key
 * cannot tell them apart. Exactly one of {@code documentBytes} and {@code pastedText} is set; the backlog fields are
 * null when no backlog is supplied.
 */
public record AnalysisInput(
        String documentName, byte[] documentBytes, String pastedText, String backlogName, byte[] backlogBytes) {}
