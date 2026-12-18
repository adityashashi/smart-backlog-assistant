package com.smartbacklog.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.smartbacklog.TestData;
import com.smartbacklog.ai.AiRequest;
import com.smartbacklog.ai.AiResponse;
import com.smartbacklog.ai.BacklogAiClient;
import com.smartbacklog.ai.MockBacklogAiClient;
import com.smartbacklog.ai.PromptBuilder;
import com.smartbacklog.config.AppProperties;
import com.smartbacklog.eval.EvalRunner;
import com.smartbacklog.input.BacklogParser;
import com.smartbacklog.input.DocumentReader;
import com.smartbacklog.input.SampleCatalog;
import com.smartbacklog.model.AnalysisResponse;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.MockFixture;
import com.smartbacklog.model.ProblemType;
import com.smartbacklog.model.TokenUsage;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.util.unit.DataSize;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
class CliRunnerTest {

    private static final String KNOWN_SENTENCE = "Customers keep asking for this.";

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @TempDir
    Path dir;

    private Path samples;
    private Path input;
    private Path backlog;
    private Path out;

    @BeforeEach
    void writeSamplesAndInputs() throws IOException {
        samples = Files.createDirectories(dir.resolve("samples"));
        Files.createDirectories(samples.resolve("mock-responses"));
        Files.createDirectories(samples.resolve("rubrics"));
        input = Files.writeString(
                Files.createDirectories(samples.resolve("inputs")).resolve(TestData.DOCUMENT_NAME),
                TestData.DOCUMENT_TEXT);
        backlog = Files.writeString(samples.resolve("lumen.backlog.json"), TestData.BACKLOG_JSON);
        Files.writeString(samples.resolve("rubrics/sample-9.json"), """
                {"id": "sample-9", "title": "Lumen notes", "useCase": "a",
                 "input": "inputs/%s", "backlog": "lumen.backlog.json", "checks": []}
                """.formatted(TestData.DOCUMENT_NAME));
        var generic = new BacklogResult(
                TestData.RESULT.summary(), List.of(), TestData.RESULT.backlogAnalysis(), List.of(), List.of());
        writeFixture("generic.json", "generic", generic);
        writeFixture(
                "sample-9.json",
                AnalysisPipeline.fixtureKey(TestData.DOCUMENT_TEXT, TestData.BACKLOG),
                TestData.RESULT);
        out = dir.resolve("out/run");
    }

    // ---- success ----

    @Test
    void mockRunWritesTheThreeFilesAndNoFixture(CapturedOutput output) throws IOException {
        var runner = mockRunner();

        // Dotted options are Spring properties, not typos.
        runner.run(args("--spring.profiles.active=cli", "--input=" + input, "--backlog=" + backlog, "--out=" + out));

        assertThat(runner.getExitCode()).isZero();
        try (var files = Files.list(out)) {
            assertThat(files.map(p -> p.getFileName().toString()))
                    .containsExactlyInAnyOrder("result.json", "stories.md", "run-log.txt");
        }
        var json = Files.readString(out.resolve("result.json"));
        assertThat(json).startsWith("{\n").endsWith("}\n");
        var response = jsonMapper.readValue(json, AnalysisResponse.class);
        assertThat(response.result()).isEqualTo(TestData.RESULT);
        assertThat(response.meta().mockFixture()).isEqualTo("sample-9.json");
        assertThat(response.meta().requestId()).matches("cli-[0-9a-f]{8}");
        assertThat(Files.readString(out.resolve("stories.md")))
                .startsWith("# Backlog increment: " + TestData.DOCUMENT_NAME);
        assertThat(output.getOut())
                .contains("Wrote " + out + " (2 stories, validation PASS, $0.0000, ")
                .contains("cli.done out=" + out + " files=result.json,stories.md,run-log.txt exit=0");
        assertThat(output).doesNotContain(KNOWN_SENTENCE);
    }

    @Test
    void runLogRepeatsTheStageLogLinesThenTheSummaryLine(CapturedOutput output) throws IOException {
        mockRunner().run(args("--input=" + input, "--backlog=" + backlog, "--out=" + out));

        var lines = Files.readAllLines(out.resolve("run-log.txt"));
        assertThat(lines)
                .extracting(line -> line.split(" ")[0])
                .containsExactly(
                        "input.parsed",
                        "backlog.parsed",
                        "prompt.built",
                        "ai.mock.hit",
                        "validation.done",
                        "analysis.done",
                        "Wrote");
        assertThat(lines.subList(0, 6))
                .allSatisfy(line -> assertThat(output.getOut()).contains(line));
        assertThat(lines.getLast()).startsWith("Wrote " + out + " (2 stories, validation PASS, $0.0000, ");
    }

    @Test
    void noBacklogMeansAnEmptyBacklog() throws IOException {
        var runner = mockRunner();

        runner.run(args("--input=" + input, "--out=" + out));

        assertThat(runner.getExitCode()).isZero();
        var response = jsonMapper.readValue(Files.readString(out.resolve("result.json")), AnalysisResponse.class);
        assertThat(response.meta().input().backlogItems()).isZero();
        assertThat(response.meta().mockFixture()).isEqualTo("generic.json");
    }

    @Test
    void theDefaultOutputDirectoryIsNamedAfterTheInput() {
        assertThat(CliRunner.defaultOut(Path.of("samples/inputs/01-pocketly-sprint-planning.md")))
                .isEqualTo(Path.of("out/01-pocketly-sprint-planning"));
        assertThat(CliRunner.defaultOut(Path.of("notes"))).isEqualTo(Path.of("out/notes"));
    }

    @Test
    void liveRunAlsoRecordsAMockFixtureForTheInput() throws IOException {
        var usage = new TokenUsage(4210, 5876, 0, 2304);
        var runner = runner(new FixedClient(
                new AiResponse(TestData.RESULT, "served-model", false, "end_turn", usage, null, "msg_1")));

        runner.run(args("--input=" + input, "--backlog=" + backlog, "--out=" + out));

        assertThat(runner.getExitCode()).isZero();
        var fixture = jsonMapper.readValue(Files.readString(out.resolve("mock-fixture.json")), MockFixture.class);
        var response = jsonMapper.readValue(Files.readString(out.resolve("result.json")), AnalysisResponse.class);
        assertThat(fixture)
                .isEqualTo(new MockFixture(
                        AnalysisPipeline.fixtureKey(TestData.DOCUMENT_TEXT, TestData.BACKLOG),
                        TestData.DOCUMENT_NAME,
                        response.meta().generatedAt(),
                        "served-model",
                        "v1",
                        TestData.RESULT));
        assertThat(Files.readString(out.resolve("run-log.txt"))).contains("$0.1348");
    }

    // ---- failures ----

    @Test
    void missingInputIsAUsageError(CapturedOutput output) {
        var runner = mockRunner();

        runner.run(args("--out=" + out));

        assertThat(runner.getExitCode()).isEqualTo(2);
        assertThat(output.getErr()).containsPattern("(?m)^ERROR invalid-request: .*--input");
        assertThat(out).doesNotExist();
    }

    @Test
    void aMisspelledOptionIsAUsageErrorNamingIt(CapturedOutput output) {
        var runner = mockRunner();

        runner.run(args("--input=" + input, "--bcklog=" + backlog, "--out=" + out));

        assertThat(runner.getExitCode()).isEqualTo(2);
        assertThat(output.getErr()).contains("ERROR invalid-request: Unknown option --bcklog");
        assertThat(out).doesNotExist();
    }

    @Test
    void anUnwritableOutputDirectoryExitsOneAfterTheAnalysis(CapturedOutput output) throws IOException {
        var blocked = Files.writeString(dir.resolve("blocked"), "a file where the output directory should go");
        var runner = mockRunner();

        runner.run(args("--input=" + input, "--out=" + blocked.resolve("run")));

        assertThat(runner.getExitCode()).isEqualTo(1);
        assertThat(output.getErr()).containsPattern("(?m)^ERROR internal-error: Cannot write to .*blocked");
    }

    @Test
    void anOutOfRangeMinScoreIsAUsageErrorBeforeAnyEvalRun(CapturedOutput output) {
        var runner = mockRunner();

        runner.run(args("--eval", "--min-score=1.5", "--out=" + out));

        assertThat(runner.getExitCode()).isEqualTo(2);
        assertThat(output.getErr()).contains("ERROR invalid-request: --min-score");
        assertThat(out).doesNotExist();
    }

    @Test
    void aBlankInputValueIsAUsageError(CapturedOutput output) {
        var runner = mockRunner();

        runner.run(args("--input=", "--out=" + out));

        assertThat(runner.getExitCode()).isEqualTo(2);
        assertThat(output.getErr()).contains("ERROR invalid-request: ");
    }

    @Test
    void aNonexistentInputIsAUsageError(CapturedOutput output) {
        var runner = mockRunner();

        runner.run(args("--input=" + dir.resolve("missing.md"), "--out=" + out));

        assertThat(runner.getExitCode()).isEqualTo(2);
        assertThat(output.getErr()).containsPattern("(?m)^ERROR invalid-request: .*missing\\.md");
        assertThat(out).doesNotExist();
    }

    @Test
    void aNonexistentBacklogIsAUsageError(CapturedOutput output) {
        var runner = mockRunner();

        runner.run(args("--input=" + input, "--backlog=" + dir.resolve("missing.json"), "--out=" + out));

        assertThat(runner.getExitCode()).isEqualTo(2);
        assertThat(output.getErr()).containsPattern("(?m)^ERROR invalid-request: .*missing\\.json");
        assertThat(out).doesNotExist();
    }

    @Test
    void aDocxInputIsRejectedWithExitCode3(CapturedOutput output) throws IOException {
        var docx = Files.write(dir.resolve("notes.docx"), new byte[] {'P', 'K', 3, 4});
        var runner = mockRunner();

        runner.run(args("--input=" + docx, "--out=" + out));

        assertThat(runner.getExitCode()).isEqualTo(3);
        assertThat(output.getErr()).containsPattern("(?m)^ERROR unsupported-file-type: .+");
        assertThat(out).doesNotExist();
    }

    @ParameterizedTest
    @CsvSource({"AI_UNAVAILABLE,4", "AI_OUTPUT_TRUNCATED,4", "ANALYSIS_REFUSED,3", "INTERNAL_ERROR,1"})
    void appExceptionsMapToExitCodesByStatus(ProblemType type, int exitCode, CapturedOutput output) {
        var runner = runner(new FailingClient(new AppException(type, "upstream said no")));

        runner.run(args("--input=" + input, "--out=" + out));

        assertThat(runner.getExitCode()).isEqualTo(exitCode);
        assertThat(output.getErr()).contains("ERROR " + type.slug() + ": upstream said no");
        assertThat(out).doesNotExist();
    }

    @Test
    void anUnexpectedExceptionIsAnInternalError(CapturedOutput output) {
        var runner = runner(new FailingClient(new IllegalStateException("boom")));

        runner.run(args("--input=" + input, "--out=" + out));

        assertThat(runner.getExitCode()).isEqualTo(1);
        assertThat(output.getErr()).containsPattern("(?m)^ERROR internal-error: .+");
        assertThat(out).doesNotExist();
    }

    // ---- helpers ----

    private record FixedClient(AiResponse response) implements BacklogAiClient {
        @Override
        public AiResponse analyze(AiRequest request) {
            return response;
        }

        @Override
        public String mode() {
            return "live";
        }
    }

    private record FailingClient(RuntimeException error) implements BacklogAiClient {
        @Override
        public AiResponse analyze(AiRequest request) {
            throw error;
        }

        @Override
        public String mode() {
            return "live";
        }
    }

    private static DefaultApplicationArguments args(String... args) {
        return new DefaultApplicationArguments(args);
    }

    private CliRunner mockRunner() {
        return runner(new MockBacklogAiClient(props(), jsonMapper));
    }

    private CliRunner runner(BacklogAiClient client) {
        var props = props();
        var reader = new DocumentReader(props);
        var parser = new BacklogParser(jsonMapper, props);
        var pipeline = new AnalysisPipeline(
                reader,
                parser,
                new PromptBuilder(props),
                client,
                new ResultValidator(),
                new CostEstimator(props),
                props);
        var renderer = new MarkdownRenderer();
        var catalog = new SampleCatalog(jsonMapper, props);
        return new CliRunner(pipeline, renderer, jsonMapper, new EvalRunner(pipeline, catalog, renderer, jsonMapper));
    }

    private AppProperties props() {
        var price = new AppProperties.Price(
                new BigDecimal("4.00"), new BigDecimal("20.00"), new BigDecimal("5.00"), new BigDecimal("0.20"));
        return new AppProperties(
                new AppProperties.Ai(
                        "mock", "test-model", "medium", 16000, Duration.ofMinutes(5), 0, true, "v1", price),
                new AppProperties.Limits(DataSize.ofMegabytes(5), DataSize.ofMegabytes(1), 150_000, 200),
                samples.toString());
    }

    private void writeFixture(String fileName, String key, BacklogResult result) throws IOException {
        var fixture = new MockFixture(key, "", "2026-12-19T00:00:00Z", "hand-written", "v1", result);
        Files.writeString(samples.resolve("mock-responses").resolve(fileName), jsonMapper.writeValueAsString(fixture));
    }
}
