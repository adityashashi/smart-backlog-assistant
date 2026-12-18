package com.smartbacklog.eval;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** The checks of one {@code samples/rubrics/*.json} file (SDD §14.3); {@code SampleCatalog} reads the header. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Rubric(String id, List<RubricCheck> checks) {}
