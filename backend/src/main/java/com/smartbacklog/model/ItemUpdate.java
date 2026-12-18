package com.smartbacklog.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

public record ItemUpdate(
        @JsonPropertyDescription("Existing backlog id") String backlogId,
        @JsonPropertyDescription("The change to make") String suggestedChange,
        @JsonPropertyDescription("One sentence") String reason) {}
