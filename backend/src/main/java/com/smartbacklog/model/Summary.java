package com.smartbacklog.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

public record Summary(
        @JsonPropertyDescription("2-4 sentences") String overview,

        @JsonPropertyDescription("Atomic requirements, each with a verbatim quote")
        List<KeyRequirement> keyRequirements,

        @JsonPropertyDescription("Explicit non-goals and deferred ideas")
        List<String> outOfScope) {}
