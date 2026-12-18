package com.smartbacklog.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

public record Duplicate(
        @JsonPropertyDescription("Requirement id") String requirementId,
        @JsonPropertyDescription("Existing backlog id") String backlogId,
        @JsonPropertyDescription("One sentence") String explanation) {}
