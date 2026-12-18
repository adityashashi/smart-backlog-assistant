package com.smartbacklog.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

public record Assumption(
        @JsonPropertyDescription("One sentence") String statement,

        @JsonPropertyDescription("Story ids that rely on it")
        List<String> storyIds) {}
