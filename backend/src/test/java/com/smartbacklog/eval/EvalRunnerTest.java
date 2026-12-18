package com.smartbacklog.eval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.smartbacklog.TestData;
import com.smartbacklog.ai.MockBacklogAiClient;
import com.smartbacklog.ai.PromptBuilder;
import com.smartbacklog.config.AppProperties;
import com.smartbacklog.input.BacklogParser;
import com.smartbacklog.input.DocumentReader;
import com.smartbacklog.input.SampleCatalog;
import com.smartbacklog.model.AnalysisResponse;
import com.smartbacklog.model.MockFixture;
import com.smartbacklog.model.RunMeta;
import com.smartbacklog.pipeline.AnalysisPipeline;
import com.smartbacklog.pipeline.CostEstimator;
import com.smartbacklog.render.MarkdownRenderer;
import com.smartbacklog.validation.ResultValidator;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.util.unit.DataSize;
import tools.jackson.databind.json.JsonMapper;

/** Runs the real pipeline with the mock client, so the harness is tested end to end without a key. */
@ExtendWith(OutputCaptureExtension.class)
class EvalRunnerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String RUBRIC = """
            {"id": "sample-x", "title": "Lumen notes", "useCase": "a", "description": "d",
             "input": "inputs/lumen.md", "backlog": "backlogs/lumen.json",
             "checks": [
               {"id": "X-01", "type": "story_count", "description": "1-2 stories", "min": 1, "max": 2},
               {"id": "X-02", "type": "story_present", "description": "pause story", "pattern": "pause"},
               {"id": "X-03", "type": "mentioned_in", "description": "archived", "pattern": "archived",
                "sections": ["openQuestions"], "required": false},
               {"id": "X-04", "type": "mentioned_in", "description": "gap", "pattern": "column layout", "sections": ["gaps"]}
             ]}
            """;

    @TempDir
    Path samples;

    @TempDir
    Path out;

    @Test
    void scoresWritesReportsAndExitsFiveBelowMinScore(CapturedOutput output) throws IOException {
        writeTestSample();

        int exit = runner(samples).run(out, 1.0);

        assertThat(exit).isEqualTo(5);
        var table = """
                Eval: mode=mock promptVersion=v1 minScore=1.00
                | Sample   | Mode | Required | Advisory | Score | Quotes verified | Validation | Result |
                |----------|------|----------|----------|-------|-----------------|------------|--------|
                | sample-x | mock | 2/3      | 1/1      | 0.67  | 2/2             | PASS       | FAIL   |
                Failed required checks:
                - sample-x X-02 story_present: no story core text matched /pause/
                """;
        assertThat(output.getOut()).contains(table);
        assertThat(out.resolve("eval-report.md")).content().isEqualTo(table);
        assertThat(output.getOut())
                .contains("eval.sample id=sample-x mode=mock required=2/3 advisory=1/1 score=0.67 result=FAIL")
                .contains("eval.done samples=1 passed=0 minScore=1.0 exit=5")
                .doesNotContain("Customers keep asking for this.");

        var report = JSON.readValue(out.resolve("eval-report.json").toFile(), EvalReport.class);
        assertThat(report.passed()).isFalse();
        var sample = report.samples().getFirst();
        assertThat(sample.score()).isEqualTo(0.67);
        assertThat(sample.checks())
                .extracting(EvalReport.CheckResult::id, EvalReport.CheckResult::passed)
                .containsExactly(tuple("X-01", true), tuple("X-02", false), tuple("X-03", true), tuple("X-04", true));
        assertThat(sample.checks())
                .allSatisfy(check -> assertThat(check.detail()).isNotBlank());

        var result = JSON.readValue(out.resolve("sample-x/result.json").toFile(), AnalysisResponse.class);
        assertThat(result.result()).isEqualTo(TestData.RESULT);
        assertThat(out.resolve("sample-x/stories.md")).content().contains("### S1. Export the reading list as CSV");
    }

    @Test
    void passesWhenEverySampleReachesMinScore(CapturedOutput output) throws IOException {
        writeTestSample();

        assertThat(runner(samples).run(out, 0.67)).isZero();
        // A passing sample still lists its failed required checks: the score hides which ones they were.
        assertThat(output.getOut())
                .contains("| 0.67  | 2/2             | PASS       | PASS   |")
                .contains("- sample-x X-02 story_present")
                .contains("eval.done samples=1 passed=1 minScore=0.67 exit=0");
    }

    @Test
    void eachSampleRunsUnderItsOwnRequestIdAndTheCallersComesBack() throws IOException {
        writeTestSample();
        MDC.put(RunMeta.MDC_REQUEST_ID, "cli-0000beef");
        try {
            runner(samples).run(out, 0);

            assertThat(MDC.get(RunMeta.MDC_REQUEST_ID)).isEqualTo("cli-0000beef");
        } finally {
            MDC.remove(RunMeta.MDC_REQUEST_ID);
        }
        var result = JSON.readValue(out.resolve("sample-x/result.json").toFile(), AnalysisResponse.class);
        assertThat(result.meta().requestId()).isEqualTo("eval-sample-x");
    }

    @Test
    void liveReportPrintsTheTotalCost() {
        var report = new EvalReport("live", "v1", 1.0, new BigDecimal("0.40442"), true, List.of());

        assertThat(report.text()).endsWith("|--------|\nTotal estimated cost: $0.4044\n");
    }

    /** Before T-17/T-14 land real fixtures every sample gets generic.json, so only the mechanics are asserted. */
    @Test
    void runsAllThreeRealSamples() throws IOException {
        int exit = runner(realSamplesDir()).run(out, 0);

        assertThat(exit).isZero();
        var report = JSON.readValue(out.resolve("eval-report.json").toFile(), EvalReport.class);
        assertThat(report.samples())
                .extracting(EvalReport.SampleScore::id)
                .containsExactly("sample-1", "sample-2", "sample-3");
        assertThat(report.samples()).allSatisfy(sample -> {
            var rubric = JSON.readValue(
                    realSamplesDir().resolve("rubrics/" + sample.id() + ".json").toFile(), Rubric.class);
            assertThat(sample.checks()).hasSameSizeAs(rubric.checks());
            assertThat(out.resolve(sample.id()).resolve("result.json")).isRegularFile();
            assertThat(out.resolve(sample.id()).resolve("stories.md")).isRegularFile();
        });
    }

    static Path realSamplesDir() {
        return Path.of(props("").samplesDir());
    }

    private void writeTestSample() throws IOException {
        for (var dir : new String[] {"rubrics", "inputs", "backlogs", "mock-responses"}) {
            Files.createDirectories(samples.resolve(dir));
        }
        Files.writeString(samples.resolve("rubrics/sample-x.json"), RUBRIC);
        Files.writeString(samples.resolve("inputs/lumen.md"), TestData.DOCUMENT_TEXT);
        Files.writeString(samples.resolve("backlogs/lumen.json"), TestData.BACKLOG_JSON);
        var key = AnalysisPipeline.fixtureKey(TestData.DOCUMENT_TEXT, TestData.BACKLOG);
        for (var fixture : new MockFixture[] {
            new MockFixture("generic", "", "2026-12-19T00:00:00Z", "hand-written", "v1", TestData.RESULT),
            new MockFixture(key, "sample-x", "2026-12-19T00:00:00Z", "hand-written", "v1", TestData.RESULT)
        }) {
            var name = fixture.sample().isEmpty() ? "generic.json" : "sample-x.json";
            Files.writeString(samples.resolve("mock-responses").resolve(name), JSON.writeValueAsString(fixture));
        }
    }

    private static EvalRunner runner(Path samplesDir) {
        var props = props(samplesDir.toString());
        var pipeline = new AnalysisPipeline(
                new DocumentReader(props),
                new BacklogParser(JSON, props),
                new PromptBuilder(props),
                new MockBacklogAiClient(props, JSON),
                new ResultValidator(),
                new CostEstimator(props),
                props);
        return new EvalRunner(pipeline, new SampleCatalog(JSON, props), new MarkdownRenderer(), JSON);
    }

    private static AppProperties props(String samplesDir) {
        var price = new AppProperties.Price(
                new BigDecimal("4.00"), new BigDecimal("20.00"), new BigDecimal("5.00"), new BigDecimal("0.20"));
        return new AppProperties(
                new AppProperties.Ai(
                        "mock", "test-model", "medium", 16000, Duration.ofMinutes(5), 0, true, "v1", price),
                new AppProperties.Limits(DataSize.ofMegabytes(5), DataSize.ofMegabytes(1), 150_000, 200),
                samplesDir);
    }
}
