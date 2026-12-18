package com.smartbacklog.pipeline;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.smartbacklog.TestData;
import com.smartbacklog.ai.AiRequest;
import com.smartbacklog.ai.AiResponse;
import com.smartbacklog.ai.BacklogAiClient;
import com.smartbacklog.ai.MockBacklogAiClient;
import com.smartbacklog.ai.PromptBuilder;
import com.smartbacklog.config.AppProperties;
import com.smartbacklog.input.BacklogParser;
import com.smartbacklog.input.DocumentReader;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.Backlog;
import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.InputInfo;
import com.smartbacklog.model.MockFixture;
import com.smartbacklog.model.ProblemType;
import com.smartbacklog.model.RunMeta;
import com.smartbacklog.model.StageTiming;
import com.smartbacklog.model.TokenUsage;
import com.smartbacklog.validation.ResultValidator;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.util.unit.DataSize;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
class AnalysisPipelineTest {

    private static final String REQUEST_ID = "req-test-1";
    private static final String SAMPLE_FIXTURE = "sample-1.json";
    private static final String KNOWN_SENTENCE = "Customers keep asking for this.";
    private static final String KNOWN_QUOTE =
            TestData.RESULT.summary().keyRequirements().getFirst().sourceQuote();

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @TempDir
    Path samples;

    @BeforeEach
    void recordFixturesAndRequestId() throws IOException {
        Files.createDirectories(samples.resolve("mock-responses"));
        var generic = new BacklogResult(
                TestData.RESULT.summary(), List.of(), TestData.RESULT.backlogAnalysis(), List.of(), List.of());
        writeFixture("generic.json", "generic", generic);
        writeFixture(
                SAMPLE_FIXTURE, AnalysisPipeline.fixtureKey(TestData.DOCUMENT_TEXT, TestData.BACKLOG), TestData.RESULT);
        MDC.put(RunMeta.MDC_REQUEST_ID, REQUEST_ID);
    }

    @AfterEach
    void clearRequestId() {
        MDC.clear();
    }

    // ---- happy path ----

    @Test
    void runsTheRecordedSampleAndFillsEveryMetaField() {
        var response = mockPipeline(150_000).run(upload(TestData.DOCUMENT_NAME, TestData.DOCUMENT_TEXT));

        assertThat(response.result()).isEqualTo(TestData.RESULT);
        assertThat(response.validation().status()).isEqualTo("PASS");
        var meta = response.meta();
        assertThat(meta.requestId()).isEqualTo(REQUEST_ID);
        assertThat(meta.mode()).isEqualTo("mock");
        assertThat(meta.model()).isEqualTo("test-model");
        assertThat(meta.fallbackUsed()).isFalse();
        assertThat(meta.promptVersion()).isEqualTo("v1");
        assertThat(meta.effort()).isEqualTo("medium");
        assertThat(meta.stopReason()).isEqualTo("mock");
        assertThat(meta.usage()).isEqualTo(new TokenUsage(0, 0, 0, 0));
        assertThat(meta.estimatedCostUsd()).isEqualTo(new BigDecimal("0.0000"));
        assertThat(meta.aiLatencyMs()).isNotNegative();
        assertThat(meta.latencyMs()).isGreaterThanOrEqualTo(meta.aiLatencyMs());
        assertThat(meta.mockFixture()).isEqualTo(SAMPLE_FIXTURE);
        assertThat(meta.fixtureKey()).isEqualTo(AnalysisPipeline.fixtureKey(TestData.DOCUMENT_TEXT, TestData.BACKLOG));
        assertThat(meta.input())
                .isEqualTo(new InputInfo(
                        TestData.DOCUMENT_NAME,
                        "markdown",
                        TestData.DOCUMENT_TEXT.length(),
                        null,
                        2,
                        sha256(TestData.DOCUMENT_TEXT)));
        assertThat(Instant.parse(meta.generatedAt())).isBeforeOrEqualTo(Instant.now());
    }

    @Test
    void stagesRunInOrderWithCountOnlyDetails() {
        var meta = mockPipeline(150_000)
                .run(upload(TestData.DOCUMENT_NAME, TestData.DOCUMENT_TEXT))
                .meta();

        assertThat(meta.stages())
                .extracting(StageTiming::stage)
                .containsExactly("parse_input", "parse_backlog", "build_prompt", "ai_call", "validate");
        assertThat(meta.stages())
                .extracting(StageTiming::detail)
                .satisfiesExactly(
                        d -> assertThat(d)
                                .isEqualTo("format=markdown chars=" + TestData.DOCUMENT_TEXT.length() + " sha="
                                        + sha256(TestData.DOCUMENT_TEXT).substring(0, 8)),
                        d -> assertThat(d).isEqualTo("items=2"),
                        d -> assertThat(d).matches("promptVersion=v1 systemChars=\\d+ userChars=\\d+"),
                        d -> assertThat(d).isEqualTo("stop=mock in=0 out=0"),
                        d -> assertThat(d)
                                .isEqualTo(
                                        "status=PASS requirements=2 verified=2 fuzzy=0 notFound=0 unsupportedStories=0"
                                                + " unknownRefs=0 warnings=0 injectionSuspected=false injectionReported=false"));
        assertThat(meta.stages()).allSatisfy(stage -> assertThat(stage.ms()).isNotNegative());
    }

    @Test
    void noBacklogIsReportedAsSourceNone() {
        var meta = mockPipeline(150_000)
                .run(new AnalysisInput(null, null, TestData.DOCUMENT_TEXT, null, null))
                .meta();

        assertThat(meta.stages().get(1).detail()).isEqualTo("items=0 source=none");
        assertThat(meta.input().backlogItems()).isZero();
        assertThat(meta.input().documentName()).isEqualTo("pasted-text");
    }

    // ---- logging ----

    @Test
    void logsOneContentFreeInfoLinePerStageWithTheRequestId(CapturedOutput output) {
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        var logger = (Logger) LoggerFactory.getLogger(AnalysisPipeline.class);
        logger.addAppender(appender);
        try {
            var meta = mockPipeline(150_000)
                    .run(upload(TestData.DOCUMENT_NAME, TestData.DOCUMENT_TEXT))
                    .meta();

            var stages = meta.stages();
            assertThat(appender.list)
                    .extracting(ILoggingEvent::getFormattedMessage)
                    .containsExactly(
                            line("input.parsed", stages.get(0)),
                            line("backlog.parsed", stages.get(1)),
                            line("prompt.built", stages.get(2)),
                            line("validation.done", stages.get(4)),
                            "analysis.done stories=2 duplicates=0 conflicts=0 gaps=1 openQuestions=1 costUsd=0.0000"
                                    + " totalMs=" + meta.latencyMs());
            assertThat(appender.list).allSatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.INFO);
                assertThat(event.getMDCPropertyMap()).containsEntry(RunMeta.MDC_REQUEST_ID, REQUEST_ID);
            });
        } finally {
            logger.detachAppender(appender);
        }
        // The ai_call stage line comes from the client itself (SDD §11.1).
        assertThat(output).contains("ai.mock.hit fixture=" + SAMPLE_FIXTURE, "analysis.done");
        assertThat(output)
                .doesNotContain(KNOWN_SENTENCE, KNOWN_QUOTE)
                .doesNotContain(AnalysisPipeline.fixtureKey(TestData.DOCUMENT_TEXT, TestData.BACKLOG));
    }

    // ---- fixture key ----

    static Stream<AnalysisInput> sameTextAnyRoute() {
        var backlog = TestData.BACKLOG_JSON.getBytes(UTF_8);
        var text = TestData.DOCUMENT_TEXT;
        return Stream.of(
                upload(TestData.DOCUMENT_NAME, text),
                new AnalysisInput(null, null, text, "backlog.json", backlog),
                upload("renamed-notes.txt", text),
                upload("windows.md", text.replace("\n", "\r\n") + "\r\n"));
    }

    @ParameterizedTest
    @MethodSource("sameTextAnyRoute")
    void theSameTextHitsTheSameFixtureWhateverItsRouteOrName(AnalysisInput input) {
        assertThat(mockPipeline(150_000).run(input).meta().mockFixture()).isEqualTo(SAMPLE_FIXTURE);
    }

    @Test
    void aDifferentBacklogChangesTheKey() {
        var input = new AnalysisInput(TestData.DOCUMENT_NAME, TestData.DOCUMENT_TEXT.getBytes(UTF_8), null, null, null);

        assertThat(mockPipeline(150_000).run(input).meta().mockFixture()).isEqualTo("generic.json");
        assertThat(AnalysisPipeline.fixtureKey(TestData.DOCUMENT_TEXT, Backlog.EMPTY))
                .isNotEqualTo(AnalysisPipeline.fixtureKey(TestData.DOCUMENT_TEXT, TestData.BACKLOG));
    }

    @Test
    void theKeyIsTheSha256OfTextSeparatorAndCanonicalBacklog() {
        var expected = sha256(TestData.DOCUMENT_TEXT + "\n\u0000\n" + BacklogParser.canonicalJson(TestData.BACKLOG));

        assertThat(AnalysisPipeline.fixtureKey(TestData.DOCUMENT_TEXT, TestData.BACKLOG))
                .isEqualTo(expected)
                .matches("[0-9a-f]{64}");
    }

    // ---- failures ----

    @Test
    void anOversizeDocumentFailsBeforeTheModelIsCalled(CapturedOutput output) {
        var props = props(10);
        var neverCalled = new FailingClient(new AppException(ProblemType.INTERNAL_ERROR, "the model was called"));

        assertThatThrownBy(
                        () -> pipeline(props, neverCalled).run(upload(TestData.DOCUMENT_NAME, TestData.DOCUMENT_TEXT)))
                .isInstanceOfSatisfying(
                        AppException.class, e -> assertThat(e.type()).isEqualTo(ProblemType.INPUT_TOO_LARGE));
        assertThat(output).doesNotContain("analysis.done");
    }

    @ParameterizedTest
    @EnumSource(
            value = ProblemType.class,
            names = {"AI_RATE_LIMITED", "AI_OUTPUT_TRUNCATED", "ANALYSIS_REFUSED"})
    void anAiFailurePropagatesUnchanged(ProblemType type, CapturedOutput output) {
        var error = new AppException(type, "upstream said no").with("refusalCategory", "cyber");
        var props = props(150_000);

        assertThatThrownBy(() -> pipeline(props, new FailingClient(error))
                        .run(upload(TestData.DOCUMENT_NAME, TestData.DOCUMENT_TEXT)))
                .isSameAs(error);
        assertThat(output).doesNotContain("analysis.done");
    }

    // ---- helpers ----

    private record FailingClient(AppException error) implements BacklogAiClient {
        @Override
        public AiResponse analyze(AiRequest request) {
            throw error;
        }

        @Override
        public String mode() {
            return "live";
        }
    }

    private static String line(String event, StageTiming stage) {
        return event + " " + stage.detail() + " ms=" + stage.ms();
    }

    private static AnalysisInput upload(String name, String text) {
        return new AnalysisInput(
                name, text.getBytes(UTF_8), null, "backlog.json", TestData.BACKLOG_JSON.getBytes(UTF_8));
    }

    private AnalysisPipeline mockPipeline(int maxDocumentChars) {
        var props = props(maxDocumentChars);
        return pipeline(props, new MockBacklogAiClient(props, jsonMapper));
    }

    private AnalysisPipeline pipeline(AppProperties props, BacklogAiClient client) {
        return new AnalysisPipeline(
                new DocumentReader(props),
                new BacklogParser(jsonMapper, props),
                new PromptBuilder(props),
                client,
                new ResultValidator(),
                new CostEstimator(props),
                props);
    }

    private AppProperties props(int maxDocumentChars) {
        var price = new AppProperties.Price(
                new BigDecimal("4.00"), new BigDecimal("20.00"), new BigDecimal("5.00"), new BigDecimal("0.20"));
        return new AppProperties(
                new AppProperties.Ai(
                        "mock", "test-model", "medium", 16000, Duration.ofMinutes(5), 0, true, "v1", price),
                new AppProperties.Limits(DataSize.ofMegabytes(5), DataSize.ofMegabytes(1), maxDocumentChars, 200),
                samples.toString());
    }

    private void writeFixture(String fileName, String key, BacklogResult result) throws IOException {
        var fixture = new MockFixture(key, "", "2026-12-19T00:00:00Z", "hand-written", "v1", result);
        Files.writeString(samples.resolve("mock-responses").resolve(fileName), jsonMapper.writeValueAsString(fixture));
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
