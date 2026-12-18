package com.smartbacklog.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.smartbacklog.TestData;
import com.smartbacklog.model.AnalysisResponse;
import com.smartbacklog.model.BacklogAnalysis;
import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.Gap;
import com.smartbacklog.model.InjectionCheck;
import com.smartbacklog.model.InputInfo;
import com.smartbacklog.model.KeyRequirement;
import com.smartbacklog.model.QuoteCheck;
import com.smartbacklog.model.QuoteStatus;
import com.smartbacklog.model.QuoteSummary;
import com.smartbacklog.model.RequirementKind;
import com.smartbacklog.model.RunMeta;
import com.smartbacklog.model.Summary;
import com.smartbacklog.model.TokenUsage;
import com.smartbacklog.model.UnknownReference;
import com.smartbacklog.model.ValidationReport;
import com.smartbacklog.model.ValidationWarning;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class MarkdownRendererTest {

    private final MarkdownRenderer renderer = new MarkdownRenderer();

    @Test
    void rendersTheFixedResponseExactlyAsTheGoldenFile() throws IOException {
        assertThat(renderer.render(response())).isEqualTo(golden());
    }

    @Test
    void emptySectionsPrintNone() {
        var empty = new BacklogResult(
                new Summary("Nothing.", List.of(), List.of()),
                List.of(),
                new BacklogAnalysis(List.of(), List.of(), List.of(), List.of()),
                List.of(),
                List.of());
        var report = new ValidationReport(
                "PASS", new QuoteSummary(0, 0, 0), List.of(), List.of(), List.of(), noInjection(), List.of());

        var markdown =
                renderer.render(new AnalysisResponse(empty, report, response().meta()));

        assertThat(markdown).contains("## Summary\n\nNothing.\n\n_None._\n\n**Out of scope**\n_None._\n");
        assertThat(markdown).contains("## User stories\n\n_None._\n");
        // Requirements, out of scope, stories, four analysis lists, questions, assumptions, warnings.
        assertThat(markdown.split("_None\\._", -1)).hasSize(11);
    }

    @Test
    void mdNeutralizesHtmlAndScriptLinksInAnyCase() {
        assertThat(MarkdownRenderer.md("<img src=x onerror=alert(1)> [x](JaVaScRiPt:go) &#58; Q&A"))
                .isEqualTo("\\<img src=x onerror=alert(1)\\> [x](JaVaScRiPt :go) \\&#58; Q&A");
    }

    /**
     * TestData's result with R2 changed to a fabricated quote (so S2 is unsupported), a {@code |} and a newline in
     * table cells, and raw HTML, a script link, an entity and an unknown id in the gap.
     */
    private static AnalysisResponse response() {
        var base = TestData.RESULT;
        var r1 = base.summary().keyRequirements().get(0);
        var r2 = new KeyRequirement(
                "R2",
                "Exports of 5,000 books finish in 10 s | p95.",
                "Exports always finish in under\nthree seconds",
                RequirementKind.NON_FUNCTIONAL);
        var result = new BacklogResult(
                new Summary(
                        base.summary().overview(),
                        List.of(r1, r2),
                        base.summary().outOfScope()),
                base.stories(),
                new BacklogAnalysis(
                        List.of(),
                        List.of(),
                        List.of(new Gap(
                                "Nobody owns the <b>CSV</b> layout; see [notes](javascript:alert(1)) & R&amp;D.",
                                List.of("R1", "S9"))),
                        base.backlogAnalysis().itemsToUpdate()),
                base.openQuestions(),
                base.assumptions());
        var gapPath = "backlogAnalysis.gaps[0].relatedIds";
        var report = new ValidationReport(
                "WARN",
                new QuoteSummary(1, 0, 1),
                List.of(
                        new QuoteCheck("R1", "summary.keyRequirements[0].sourceQuote", QuoteStatus.VERIFIED, 1.0),
                        new QuoteCheck("R2", "summary.keyRequirements[1].sourceQuote", QuoteStatus.NOT_FOUND, 0.42),
                        new QuoteCheck("Q1", "openQuestions[0].sourceQuote", QuoteStatus.VERIFIED, 1.0)),
                List.of("S2"),
                List.of(new UnknownReference(gapPath, "S9", "any")),
                noInjection(),
                List.of(
                        new ValidationWarning(
                                "QUOTE_NOT_FOUND",
                                "summary.keyRequirements[1].sourceQuote",
                                "R2: quote not in source."),
                        new ValidationWarning("UNSUPPORTED_STORY", "stories[1]", "S2 cites no verified requirement."),
                        new ValidationWarning("UNKNOWN_REFERENCE", gapPath, "Unknown id S9 (expected any).")));
        var meta = new RunMeta(
                "req-1",
                "live",
                "test-model",
                false,
                "v1",
                "medium",
                "end_turn",
                new TokenUsage(4210, 5876, 0, 2304),
                new BigDecimal("0.1348"),
                41877,
                41790,
                null,
                null,
                new InputInfo(TestData.DOCUMENT_NAME, "markdown", 412, null, 2, "9b1e04aa"),
                List.of(),
                "2026-12-19T10:12:03Z");
        return new AnalysisResponse(result, report, meta);
    }

    private static InjectionCheck noInjection() {
        return new InjectionCheck(false, List.of(), false);
    }

    private static String golden() throws IOException {
        try (var in = MarkdownRendererTest.class.getResourceAsStream("/render/expected-stories.md")) {
            return new String(Objects.requireNonNull(in).readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
