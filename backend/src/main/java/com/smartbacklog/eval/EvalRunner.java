package com.smartbacklog.eval;

import com.smartbacklog.eval.EvalReport.SampleScore;
import com.smartbacklog.input.SampleCatalog;
import com.smartbacklog.model.AnalysisResponse;
import com.smartbacklog.pipeline.AnalysisInput;
import com.smartbacklog.pipeline.AnalysisPipeline;
import com.smartbacklog.render.MarkdownRenderer;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** {@code --eval}: every sample through the pipeline in the current mode, scored by its rubric (SDD §5.5). */
@Component
public class EvalRunner {

    public static final int EXIT_BELOW_MIN_SCORE = 5;
    private static final Logger log = LoggerFactory.getLogger(EvalRunner.class);

    private final AnalysisPipeline pipeline;
    private final SampleCatalog catalog;
    private final MarkdownRenderer renderer;
    private final JsonMapper jsonMapper;

    public EvalRunner(
            AnalysisPipeline pipeline, SampleCatalog catalog, MarkdownRenderer renderer, JsonMapper jsonMapper) {
        this.pipeline = pipeline;
        this.catalog = catalog;
        this.renderer = renderer;
        this.jsonMapper = jsonMapper;
    }

    /**
     * Returns 0, or {@link #EXIT_BELOW_MIN_SCORE} when a sample scores below {@code minScore}. A pipeline
     * {@code AppException} propagates, so the CLI maps it like any other run; files are written only after every
     * sample succeeded.
     */
    public int run(Path outDir, double minScore) throws IOException {
        var rubricsDir = catalog.rubricsDir();
        List<Path> files;
        try (var listing = Files.list(rubricsDir)) {
            files = listing.filter(f -> f.toString().endsWith(".json")).sorted().toList();
        }
        if (files.isEmpty()) {
            throw new IllegalStateException("no rubrics in " + rubricsDir);
        }
        // All rubrics load before the first (possibly paid) model call, so a typo costs nothing.
        var rubrics = files.stream().map(file -> Rubric.load(file, jsonMapper)).toList();
        var responses = new ArrayList<AnalysisResponse>();
        var scores = new ArrayList<SampleScore>();
        for (var rubric : rubrics) {
            var document = rubricsDir.resolveSibling(rubric.input());
            var backlog = rubricsDir.resolveSibling(rubric.backlog());
            var input = new AnalysisInput(
                    document.getFileName().toString(),
                    Files.readAllBytes(document),
                    null,
                    backlog.getFileName().toString(),
                    Files.readAllBytes(backlog));
            AnalysisResponse response;
            try (var ignored = MDC.putCloseable("requestId", "eval-" + rubric.id())) {
                response = pipeline.run(input);
            }
            var checks = rubric.checks().stream()
                    .map(c -> RubricEvaluator.evaluate(c, response.result()))
                    .toList();
            var score = SampleScore.of(rubric.id(), response, checks, minScore);
            log.info(
                    "eval.sample id={} mode={} required={}/{} advisory={}/{} score={} result={}",
                    score.id(),
                    score.mode(),
                    score.requiredPassed(),
                    score.requiredTotal(),
                    score.advisoryPassed(),
                    score.advisoryTotal(),
                    String.format(Locale.ROOT, "%.2f", score.score()),
                    score.passed() ? "PASS" : "FAIL");
            responses.add(response);
            scores.add(score);
        }
        var meta = responses.getFirst().meta();
        var cost = responses.stream().map(r -> r.meta().estimatedCostUsd()).reduce(BigDecimal.ZERO, BigDecimal::add);
        long passed = scores.stream().filter(SampleScore::passed).count();
        var report = new EvalReport(meta.mode(), meta.promptVersion(), minScore, cost, passed == scores.size(), scores);

        for (int i = 0; i < rubrics.size(); i++) {
            var dir = Files.createDirectories(outDir.resolve(rubrics.get(i).id()));
            Files.writeString(dir.resolve("result.json"), json(responses.get(i)));
            Files.writeString(dir.resolve("stories.md"), renderer.render(responses.get(i)));
        }
        Files.writeString(outDir.resolve("eval-report.json"), json(report));
        Files.writeString(outDir.resolve("eval-report.md"), report.text());
        System.out.print(report.text());

        int exit = report.passed() ? 0 : EXIT_BELOW_MIN_SCORE;
        log.info("eval.done samples={} passed={} minScore={} exit={}", scores.size(), passed, minScore, exit);
        return exit;
    }

    // Pretty-printed with a trailing newline, the same as the CLI's result.json (SDD §10.2).
    private String json(Object value) {
        return jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsString(value) + "\n";
    }
}
