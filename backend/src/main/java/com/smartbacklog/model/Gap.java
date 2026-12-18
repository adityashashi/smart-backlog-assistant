package com.smartbacklog.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

public record Gap(
        @JsonPropertyDescription("What is missing, one or two sentences")
        String description,

        @JsonPropertyDescription("Requirement, story or backlog ids")
        List<String> relatedIds) {}
