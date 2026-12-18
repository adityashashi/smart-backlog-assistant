package com.smartbacklog.api;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.smartbacklog.TestData;
import com.smartbacklog.ai.AiRequest;
import com.smartbacklog.ai.AiResponse;
import com.smartbacklog.ai.BacklogAiClient;
import com.smartbacklog.input.SampleCatalog;
import com.smartbacklog.input.SampleInfo;
import com.smartbacklog.model.AnalysisResponse;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.InjectionCheck;
import com.smartbacklog.model.InputInfo;
import com.smartbacklog.model.ProblemType;
import com.smartbacklog.model.QuoteSummary;
import com.smartbacklog.model.RunMeta;
import com.smartbacklog.model.TokenUsage;
import com.smartbacklog.model.ValidationReport;
import com.smartbacklog.pipeline.AnalysisInput;
import com.smartbacklog.pipeline.AnalysisPipeline;
import com.smartbacklog.render.MarkdownRenderer;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@WebMvcTest
@Import(MarkdownRenderer.class) // real renderer: the export's null handling depends on what it throws
@TestPropertySource(properties = "app.ai.mode=mock")
class AnalyzeControllerTest {

    static final String URN = "urn:smart-backlog:problem:";

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JsonMapper jsonMapper;

    @MockitoBean
    AnalysisPipeline pipeline;

    @MockitoBean
    SampleCatalog samples;

    /** The health endpoint reads the resolved mode from the client bean, which is not part of the web slice. */
    @TestConfiguration
    static class AiClientStub {
        @Bean
        BacklogAiClient backlogAiClient() {
            return new BacklogAiClient() {
                @Override
                public AiResponse analyze(AiRequest request) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public String mode() {
                    return "mock";
                }
            };
        }
    }

    @BeforeEach
    void pipelineEchoesTheRequestId() {
        given(pipeline.run(any())).willAnswer(call -> response(MDC.get("requestId")));
    }

    @Test
    void analyzeUploadPassesFileAndBacklogToThePipeline() {
        var result = mvc.post()
                .uri("/api/analyze")
                .multipart()
                .file(new MockMultipartFile("document", "notes.md", "text/markdown", "# Notes".getBytes(UTF_8)))
                .file(new MockMultipartFile("backlog", "b.json", "application/json", "[]".getBytes(UTF_8)))
                .exchange();

        assertThat(result)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.result.summary.overview")
                .isNotNull();
        var input = capturedInput();
        assertThat(input.documentName()).isEqualTo("notes.md");
        assertThat(input.documentBytes()).isEqualTo("# Notes".getBytes(UTF_8));
        assertThat(input.pastedText()).isNull();
        assertThat(input.backlogName()).isEqualTo("b.json");
        assertThat(input.backlogBytes()).isEqualTo("[]".getBytes(UTF_8));
    }

    @Test
    void analyzePastedTextWithoutBacklog() {
        var result = mvc.post()
                .uri("/api/analyze")
                .multipart()
                .param("text", "Users want CSV export.")
                .exchange();

        assertThat(result).hasStatusOk();
        var input = capturedInput();
        assertThat(input.documentName()).isEqualTo("pasted-text");
        assertThat(input.documentBytes()).isNull();
        assertThat(input.pastedText()).isEqualTo("Users want CSV export.");
        assertThat(input.backlogName()).isNull();
        assertThat(input.backlogBytes()).isNull();
    }

    @Test
    void neitherDocumentNorTextIsAnInvalidRequest() {
        var result = mvc.post().uri("/api/analyze").multipart().exchange();

        assertProblem(result, ProblemType.INVALID_REQUEST);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.detail")
                .isEqualTo("Provide exactly one of 'document' (file) or 'text' (pasted text).");
        verifyNoInteractions(pipeline);
    }

    @Test
    void bothDocumentAndTextIsAnInvalidRequest() {
        var result = mvc.post()
                .uri("/api/analyze")
                .multipart()
                .file(new MockMultipartFile("document", "notes.md", "text/markdown", "# Notes".getBytes(UTF_8)))
                .param("text", "also text")
                .exchange();

        assertProblem(result, ProblemType.INVALID_REQUEST);
        verifyNoInteractions(pipeline);
    }

    @Test
    void aNonMultipartBodyIsAnInvalidRequest() {
        var result = mvc.post()
                .uri("/api/analyze")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .exchange();

        assertProblem(result, ProblemType.INVALID_REQUEST);
    }

    @Test
    void listsSamples() {
        given(samples.list())
                .willReturn(List.of(new SampleInfo(
                        "sample-1",
                        "Pocketly",
                        "a",
                        "01.md",
                        "01.backlog.json",
                        Path.of("/secret/01.md"),
                        Path.of("/secret/01.backlog.json"))));

        var result = mvc.get().uri("/api/samples").exchange();

        assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                        [{"id": "sample-1", "title": "Pocketly", "useCase": "a",
                          "documentName": "01.md", "backlogName": "01.backlog.json"}]""");
    }

    @Test
    void analyzeSampleReadsItsFiles(@TempDir Path dir) throws IOException {
        var doc = Files.writeString(dir.resolve("01.md"), "# Sample");
        var backlog = Files.writeString(dir.resolve("01.backlog.json"), "[]");
        given(samples.find("sample-1"))
                .willReturn(new SampleInfo("sample-1", "t", "a", "01.md", "01.backlog.json", doc, backlog));

        var result = mvc.post().uri("/api/samples/sample-1/analyze").exchange();

        assertThat(result).hasStatusOk();
        var input = capturedInput();
        assertThat(input.documentName()).isEqualTo("01.md");
        assertThat(input.documentBytes()).isEqualTo("# Sample".getBytes(UTF_8));
        assertThat(input.pastedText()).isNull();
        assertThat(input.backlogName()).isEqualTo("01.backlog.json");
        assertThat(input.backlogBytes()).isEqualTo("[]".getBytes(UTF_8));
    }

    @Test
    void unknownSampleIsNotFound() {
        given(samples.find("nope"))
                .willThrow(new AppException(ProblemType.SAMPLE_NOT_FOUND, "No sample has id 'nope'."));

        assertProblem(mvc.post().uri("/api/samples/nope/analyze").exchange(), ProblemType.SAMPLE_NOT_FOUND);
    }

    @Test
    void exportsMarkdownAsAnAttachment() {
        var result = mvc.post()
                .uri("/api/export/markdown")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(response("req-1")))
                .exchange();

        assertThat(result)
                .hasStatusOk()
                .hasHeader("Content-Type", "text/markdown;charset=UTF-8")
                .hasHeader("Content-Disposition", "attachment; filename=\"stories.md\"")
                .bodyText()
                .startsWith("# Backlog increment: " + TestData.DOCUMENT_NAME + "\n");
    }

    @Test
    void malformedExportBodyIsAnInvalidRequest() {
        var result = mvc.post()
                .uri("/api/export/markdown")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{not json")
                .exchange();

        assertProblem(result, ProblemType.INVALID_REQUEST);
    }

    @Test
    void exportBodyWithoutTheEnvelopeIsAnInvalidRequest() {
        var result = mvc.post()
                .uri("/api/export/markdown")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .exchange();

        assertProblem(result, ProblemType.INVALID_REQUEST);
    }

    @Test
    void exportBodyWithNullNestedFieldsIsAnInvalidRequest() {
        ObjectNode body = jsonMapper.valueToTree(response("req-1"));
        body.withObject("result").putNull("summary");

        var result = mvc.post()
                .uri("/api/export/markdown")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.toString())
                .exchange();

        assertProblem(result, ProblemType.INVALID_REQUEST);
    }

    @Test
    void healthReportsTheResolvedModeAndConfiguredModel() {
        var result = mvc.get().uri("/api/health").exchange();

        assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                        {"status": "UP", "mode": "mock", "model": "claude-opus-5-5",
                         "promptVersion": "v1", "effort": "medium"}""");
    }

    @Test
    void validRequestIdIsEchoedAndReachesMeta() {
        var result = mvc.post()
                .uri("/api/analyze")
                .header("X-Request-Id", "client-req.42")
                .multipart()
                .param("text", "Users want CSV export.")
                .exchange();

        assertThat(result).hasHeader("X-Request-Id", "client-req.42");
        assertThat(result).bodyJson().extractingPath("$.meta.requestId").isEqualTo("client-req.42");
    }

    @Test
    void invalidRequestIdIsReplacedAndMatchesTheProblemRequestId() {
        var result = mvc.post()
                .uri("/api/analyze")
                .header("X-Request-Id", "../etc")
                .multipart()
                .exchange();

        var id = result.getResponse().getHeader("X-Request-Id");
        assertThat(id).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
        assertThat(result).bodyJson().extractingPath("$.requestId").isEqualTo(id);
    }

    private AnalysisInput capturedInput() {
        var captor = ArgumentCaptor.forClass(AnalysisInput.class);
        verify(pipeline).run(captor.capture());
        return captor.getValue();
    }

    static void assertProblem(MvcTestResult result, ProblemType type) {
        assertThat(result).hasStatus(type.status()).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        var body = assertThat(result).bodyJson();
        body.extractingPath("$.type").isEqualTo(URN + type.slug());
        body.extractingPath("$.title").isEqualTo(type.title());
        body.extractingPath("$.status").isEqualTo(type.status());
        body.extractingPath("$.retryable").isEqualTo(type.retryable());
        body.extractingPath("$.requestId").isEqualTo(result.getResponse().getHeader("X-Request-Id"));
        body.extractingPath("$.instance").isEqualTo(result.getRequest().getRequestURI());
        body.extractingPath("$.detail").isNotNull();
    }

    static AnalysisResponse response(String requestId) {
        var validation = new ValidationReport(
                "PASS",
                new QuoteSummary(1, 0, 0),
                List.of(),
                List.of(),
                List.of(),
                new InjectionCheck(false, List.of(), false),
                List.of());
        var meta = new RunMeta(
                requestId,
                "mock",
                "claude-opus-5-5",
                false,
                "v1",
                "medium",
                "mock",
                new TokenUsage(0, 0, 0, 0),
                new BigDecimal("0.0000"),
                12,
                3,
                "generic.json",
                null,
                new InputInfo(TestData.DOCUMENT_NAME, "markdown", 412, null, 2, "9b1e04aa"),
                List.of(),
                "2026-12-19T10:12:03Z");
        return new AnalysisResponse(TestData.RESULT, validation, meta);
    }
}
