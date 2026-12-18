package com.smartbacklog.validation;

import com.smartbacklog.model.QuoteStatus;

/** Checks quotes against one document (SDD §9.2); built once per document so its normalization runs once. */
public final class QuoteMatcher {

    public static final double FUZZY_THRESHOLD = 0.85;

    public record Match(QuoteStatus status, double score) {}

    public QuoteMatcher(String documentText) {}

    public Match match(String quote) {
        throw new UnsupportedOperationException("T-03");
    }

    /** Steps 1–6 of SDD §9.2, shared with the injection tripwire (§9.6). */
    public static String norm(String text) {
        throw new UnsupportedOperationException("T-03");
    }
}
