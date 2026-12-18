package com.smartbacklog.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

public record OpenQuestion(
        @JsonPropertyDescription("Q1, Q2, ...") String id,

        @JsonPropertyDescription("The question to ask the stakeholders")
        String question,

        @JsonPropertyDescription("Verbatim span of the source that raises it, or empty")
        String sourceQuote,

        @JsonPropertyDescription("Story ids it affects") List<String> storyIds) {}
