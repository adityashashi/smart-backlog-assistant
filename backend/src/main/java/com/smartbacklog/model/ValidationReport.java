package com.smartbacklog.model;

import java.util.List;

/** {@code status} is "PASS" when {@code warnings} is empty, else "WARN" (SDD §9). */
public record ValidationReport(
        String status,
        QuoteSummary quotes,
        List<QuoteCheck> quoteChecks,
        List<String> unsupportedStoryIds,
        List<UnknownReference> unknownReferences,
        InjectionCheck injection,
        List<ValidationWarning> warnings) {}
