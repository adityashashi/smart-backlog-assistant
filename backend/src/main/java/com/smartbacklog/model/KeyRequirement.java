package com.smartbacklog.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

public record KeyRequirement(
        @JsonPropertyDescription("R1, R2, ...") String id,

        @JsonPropertyDescription("Normalized requirement, one sentence")
        String statement,

        @JsonPropertyDescription("Verbatim contiguous span of the source, 5-40 words")
        String sourceQuote,

        @JsonPropertyDescription("FUNCTIONAL, NON_FUNCTIONAL or CONSTRAINT")
        RequirementKind kind) {}
