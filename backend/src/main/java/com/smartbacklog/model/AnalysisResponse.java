package com.smartbacklog.model;

/** What every successful analysis returns: REST body, CLI {@code result.json} and eval output (SDD §4.3). */
public record AnalysisResponse(BacklogResult result, ValidationReport validation, RunMeta meta) {}
