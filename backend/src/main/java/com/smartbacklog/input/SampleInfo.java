package com.smartbacklog.input;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.nio.file.Path;

/**
 * A built-in sample from a {@code samples/rubrics/*.json} header. The first five components are the
 * {@code GET /api/samples} body (SDD §5.1); the resolved paths stay server-side.
 */
public record SampleInfo(
        String id,
        String title,
        String useCase,
        String documentName,
        String backlogName,
        @JsonIgnore Path documentPath,
        @JsonIgnore Path backlogPath) {}
