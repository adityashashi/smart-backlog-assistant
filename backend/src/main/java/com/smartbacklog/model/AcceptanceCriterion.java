package com.smartbacklog.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

public record AcceptanceCriterion(
        @JsonPropertyDescription("Precondition") String given,
        @JsonPropertyDescription("Action or event") String when,
        @JsonPropertyDescription("Observable outcome") String then) {}
