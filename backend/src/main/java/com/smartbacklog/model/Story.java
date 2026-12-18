package com.smartbacklog.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

public record Story(
        @JsonPropertyDescription("S1, S2, ...") String id,

        @JsonPropertyDescription("Imperative, about 8 words max")
        String title,

        @JsonPropertyDescription("As a {role}") String role,
        @JsonPropertyDescription("I want {goal}") String goal,
        @JsonPropertyDescription("So that {benefit}") String benefit,

        @JsonPropertyDescription("1-3 sentences of context from the source")
        String description,

        @JsonPropertyDescription("2-5 Given/When/Then criteria")
        List<AcceptanceCriterion> acceptanceCriteria,

        @JsonPropertyDescription("MoSCoW priority") Priority priority,

        @JsonPropertyDescription("One sentence naming the signal in the source")
        String priorityRationale,

        @JsonPropertyDescription("Work category") Category category,
        @JsonPropertyDescription("Relative T-shirt size") Estimate estimate,

        @JsonPropertyDescription("Requirement ids this story implements, at least 1")
        List<String> sourceRefs,

        @JsonPropertyDescription("Existing backlog ids in the same area")
        List<String> relatedBacklogIds) {}
