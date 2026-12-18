package com.smartbacklog.pipeline;

import com.smartbacklog.input.SampleInfo;
import java.io.IOException;
import java.nio.file.Files;

/**
 * One analysis request, the same for upload, paste, sample and CLI (SDD §5.2), so the pipeline and the fixture key
 * cannot tell them apart. Exactly one of {@code documentBytes} and {@code pastedText} is set; the backlog fields are
 * null when no backlog is supplied.
 */
public record AnalysisInput(
        String documentName, byte[] documentBytes, String pastedText, String backlogName, byte[] backlogBytes) {

    /** A built-in sample, read the same way for {@code POST /api/samples/{id}/analyze} and {@code --eval}. */
    public static AnalysisInput fromSample(SampleInfo sample) throws IOException {
        return new AnalysisInput(
                sample.documentName(),
                Files.readAllBytes(sample.documentPath()),
                null,
                sample.backlogName(),
                Files.readAllBytes(sample.backlogPath()));
    }
}
