package com.smartbacklog.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/**
 * The structured output the model fills (SDD §4.2). Component order is the JSON schema order: the summary with its
 * verbatim quotes comes before the stories, so the model grounds its requirements before it writes stories.
 */
public record BacklogResult(
        @JsonPropertyDescription("Overview and key requirements with verbatim source quotes; fill this first")
        Summary summary,

        @JsonPropertyDescription("INVEST user stories, each citing requirement ids in sourceRefs")
        List<Story> stories,

        @JsonPropertyDescription("Duplicates, conflicts, gaps and suggested updates against the existing backlog")
        BacklogAnalysis backlogAnalysis,

        @JsonPropertyDescription("Questions the source leaves open, instead of invented answers")
        List<OpenQuestion> openQuestions,

        @JsonPropertyDescription("Assumptions the stories rely on that the source does not state")
        List<Assumption> assumptions) {}
