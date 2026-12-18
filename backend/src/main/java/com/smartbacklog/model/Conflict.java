package com.smartbacklog.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

public record Conflict(
        @JsonPropertyDescription("What contradicts what, one or two sentences")
        String description,

        @JsonPropertyDescription("Requirement ids involved") List<String> requirementIds,
        @JsonPropertyDescription("Backlog ids involved") List<String> backlogIds) {}
