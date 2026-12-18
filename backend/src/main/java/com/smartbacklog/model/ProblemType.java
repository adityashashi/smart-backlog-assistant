package com.smartbacklog.model;

/**
 * The error catalogue (SDD §5.3): the single source of slug, HTTP status, title and retryable for the REST
 * ProblemDetail, the CLI exit code and the logs.
 */
public enum ProblemType {
    INVALID_REQUEST("invalid-request", 400, "Invalid request", false),
    INVALID_BACKLOG("invalid-backlog", 400, "Invalid backlog", false),
    SAMPLE_NOT_FOUND("sample-not-found", 404, "Sample not found", false),
    INPUT_TOO_LARGE("input-too-large", 413, "Input too large", false),
    UNSUPPORTED_FILE_TYPE("unsupported-file-type", 415, "Unsupported file type", false),
    EMPTY_DOCUMENT("empty-document", 422, "Empty document", false),
    UNREADABLE_PDF("unreadable-pdf", 422, "Unreadable PDF", false),
    ANALYSIS_REFUSED("analysis-refused", 422, "Analysis refused", false),
    INTERNAL_ERROR("internal-error", 500, "Internal error", false),
    // 502 for the model's output: the upstream answered, but with something we cannot use.
    AI_OUTPUT_TRUNCATED("ai-output-truncated", 502, "AI output truncated", false),
    AI_OUTPUT_INVALID("ai-output-invalid", 502, "AI output invalid", true),
    AI_AUTH_FAILED("ai-auth-failed", 502, "AI authentication failed", false),
    AI_REQUEST_REJECTED("ai-request-rejected", 502, "AI request rejected", false),
    AI_RATE_LIMITED("ai-rate-limited", 503, "AI rate limited", true),
    AI_UNAVAILABLE("ai-unavailable", 503, "AI service unavailable", true),
    AI_TIMEOUT("ai-timeout", 504, "AI timeout", true);

    private final String slug;
    private final int status;
    private final String title;
    private final boolean retryable;

    ProblemType(String slug, int status, String title, boolean retryable) {
        this.slug = slug;
        this.status = status;
        this.title = title;
        this.retryable = retryable;
    }

    public String slug() {
        return slug;
    }

    public int status() {
        return status;
    }

    public String title() {
        return title;
    }

    public boolean retryable() {
        return retryable;
    }
}
