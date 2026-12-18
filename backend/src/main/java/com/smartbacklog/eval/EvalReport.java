package com.smartbacklog.eval;

import com.smartbacklog.model.AnalysisResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;

/** {@code eval-report.json}; {@link #text()} is the stdout table and {@code eval-report.md} (SDD §14.3). */
public record EvalReport(
        String mode,
        String promptVersion,
        double minScore,
        BigDecimal totalCostUsd,
        boolean passed,
        List<SampleScore> samples) {

    private static final String HEAD = """
            Eval: mode=%s promptVersion=%s minScore=%.2f
            | Sample   | Mode | Required | Advisory | Score | Quotes verified | Validation | Result |
            |----------|------|----------|----------|-------|-----------------|------------|--------|
            """;
    private static final String ROW = "| %-8s | %-4s | %-8s | %-8s | %-5.2f | %-15s | %-10s | %-6s |\n";

    public record CheckResult(String id, String type, boolean required, boolean passed, String detail) {}

    public record SampleScore(
            String id,
            String mode,
            int requiredPassed,
            int requiredTotal,
            int advisoryPassed,
            int advisoryTotal,
            double score,
            int quotesVerified,
            int quotesTotal,
            String validation,
            boolean passed,
            List<CheckResult> checks) {

        static SampleScore of(String id, AnalysisResponse response, List<CheckResult> checks, double minScore) {
            var required = checks.stream().filter(CheckResult::required).toList();
            int requiredPassed =
                    (int) required.stream().filter(CheckResult::passed).count();
            int advisoryPassed = (int)
                    checks.stream().filter(c -> !c.required() && c.passed()).count();
            // Rounded before the comparison, so the printed score and the pass/fail verdict never disagree.
            double score = required.isEmpty() ? 1.0 : Math.round(100.0 * requiredPassed / required.size()) / 100.0;
            var q = response.validation().quotes();
            return new SampleScore(
                    id,
                    response.meta().mode(),
                    requiredPassed,
                    required.size(),
                    advisoryPassed,
                    checks.size() - required.size(),
                    score,
                    q.verified(),
                    q.verified() + q.fuzzy() + q.notFound(),
                    response.validation().status(),
                    score >= minScore,
                    checks);
        }
    }

    public String text() {
        var out = new StringBuilder(String.format(Locale.ROOT, HEAD, mode, promptVersion, minScore));
        for (var s : samples) {
            out.append(String.format(
                    Locale.ROOT,
                    ROW,
                    s.id(),
                    s.mode(),
                    s.requiredPassed() + "/" + s.requiredTotal(),
                    s.advisoryPassed() + "/" + s.advisoryTotal(),
                    s.score(),
                    s.quotesVerified() + "/" + s.quotesTotal(),
                    s.validation(),
                    s.passed() ? "PASS" : "FAIL"));
        }
        var failed = samples.stream()
                .flatMap(s -> s.checks().stream()
                        .filter(c -> c.required() && !c.passed())
                        .map(c -> "- %s %s %s: %s\n".formatted(s.id(), c.id(), c.type(), c.detail())))
                .toList();
        if (!failed.isEmpty()) {
            out.append("Failed required checks:\n").append(String.join("", failed));
        }
        if (!"mock".equals(mode)) {
            out.append("Total estimated cost: $")
                    .append(totalCostUsd.setScale(4, RoundingMode.HALF_UP).toPlainString())
                    .append('\n');
        }
        return out.toString();
    }
}
