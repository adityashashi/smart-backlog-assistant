package com.smartbacklog.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

public record BacklogAnalysis(
        @JsonPropertyDescription("Requirements already covered by a backlog item")
        List<Duplicate> duplicates,

        @JsonPropertyDescription("Contradictions within the source or with the backlog")
        List<Conflict> conflicts,

        @JsonPropertyDescription("Missing ownership, decisions or requirements")
        List<Gap> gaps,

        @JsonPropertyDescription("Existing items the source adds detail to")
        List<ItemUpdate> itemsToUpdate) {}
