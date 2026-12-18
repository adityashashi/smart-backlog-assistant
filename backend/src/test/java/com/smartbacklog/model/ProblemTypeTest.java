package com.smartbacklog.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import org.junit.jupiter.api.Test;

class ProblemTypeTest {

    @Test
    void matchesTheSddErrorCatalogue() {
        assertThat(ProblemType.values())
                .extracting(ProblemType::slug, ProblemType::status, ProblemType::title, ProblemType::retryable)
                .containsExactly(
                        tuple("invalid-request", 400, "Invalid request", false),
                        tuple("invalid-backlog", 400, "Invalid backlog", false),
                        tuple("sample-not-found", 404, "Sample not found", false),
                        tuple("input-too-large", 413, "Input too large", false),
                        tuple("unsupported-file-type", 415, "Unsupported file type", false),
                        tuple("empty-document", 422, "Empty document", false),
                        tuple("unreadable-pdf", 422, "Unreadable PDF", false),
                        tuple("analysis-refused", 422, "Analysis refused", false),
                        tuple("internal-error", 500, "Internal error", false),
                        tuple("ai-output-truncated", 502, "AI output truncated", false),
                        tuple("ai-output-invalid", 502, "AI output invalid", true),
                        tuple("ai-auth-failed", 502, "AI authentication failed", false),
                        tuple("ai-request-rejected", 502, "AI request rejected", false),
                        tuple("ai-rate-limited", 503, "AI rate limited", true),
                        tuple("ai-unavailable", 503, "AI service unavailable", true),
                        tuple("ai-timeout", 504, "AI timeout", true));
    }

    @Test
    void appExceptionCarriesTypeDetailRetryAfterAndProperties() {
        var e = new AppException(ProblemType.AI_RATE_LIMITED, "Slow down.", 7).with("refusalCategory", "cyber");

        assertThat(e.type()).isEqualTo(ProblemType.AI_RATE_LIMITED);
        assertThat(e.detail()).isEqualTo("Slow down.").isEqualTo(e.getMessage());
        assertThat(e.retryAfterSeconds()).isEqualTo(7);
        assertThat(e.properties()).containsExactly(java.util.Map.entry("refusalCategory", "cyber"));
        assertThat(new AppException(ProblemType.INTERNAL_ERROR, "x").retryAfterSeconds())
                .isNull();
    }
}
