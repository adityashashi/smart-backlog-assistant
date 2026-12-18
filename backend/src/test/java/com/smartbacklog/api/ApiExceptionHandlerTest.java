package com.smartbacklog.api;

import static com.smartbacklog.api.AnalyzeControllerTest.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import com.smartbacklog.input.SampleCatalog;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.ProblemType;
import com.smartbacklog.pipeline.AnalysisPipeline;
import com.smartbacklog.render.MarkdownRenderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@WebMvcTest
@Import(AnalyzeControllerTest.AiClientStub.class)
@TestPropertySource(properties = "app.ai.mode=mock")
@ExtendWith(OutputCaptureExtension.class)
class ApiExceptionHandlerTest {

    static final String DOCUMENT_SENTENCE = "Readers can export their reading list as CSV.";

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    AnalysisPipeline pipeline;

    @MockitoBean
    SampleCatalog samples;

    @MockitoBean
    MarkdownRenderer renderer;

    @ParameterizedTest
    @EnumSource(ProblemType.class)
    void everyProblemTypeRendersTheFullProblemDetail(ProblemType type) {
        Integer retryAfter = type == ProblemType.AI_RATE_LIMITED ? 30 : null;
        given(pipeline.run(any())).willThrow(new AppException(type, "Detail for " + type.slug() + ".", retryAfter));

        var result = analyzeText();

        assertProblem(result, type);
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("Detail for " + type.slug() + ".");
        if (type == ProblemType.AI_RATE_LIMITED) {
            assertThat(result).hasHeader("Retry-After", "30");
        } else {
            assertThat(result).doesNotContainHeader("Retry-After");
        }
    }

    @Test
    void extensionMembersReachTheBody() {
        given(pipeline.run(any()))
                .willThrow(new AppException(ProblemType.ANALYSIS_REFUSED, "Refused.").with("refusalCategory", "cyber"));

        var result = analyzeText();

        assertProblem(result, ProblemType.ANALYSIS_REFUSED);
        assertThat(result).bodyJson().extractingPath("$.refusalCategory").isEqualTo("cyber");
    }

    @Test
    void unexpectedExceptionIsAGenericInternalError(CapturedOutput output) throws Exception {
        given(pipeline.run(any())).willThrow(new IllegalStateException("boom at " + DOCUMENT_SENTENCE));

        var result = analyzeText();

        assertProblem(result, ProblemType.INTERNAL_ERROR);
        var body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain("boom", DOCUMENT_SENTENCE, "IllegalStateException", "at com.");
        assertThat(output).contains("request.failed type=internal-error status=500");
    }

    @Test
    void rejectionsAreLoggedWithoutContent(CapturedOutput output) {
        given(pipeline.run(any())).willThrow(new AppException(ProblemType.INPUT_TOO_LARGE, "Too large."));

        analyzeText();

        assertThat(output).contains("request.rejected type=input-too-large status=413");
        assertThat(output).contains("request.received endpoint=/api/analyze source=text docName=pasted-text");
        assertThat(output).doesNotContain(DOCUMENT_SENTENCE);
    }

    @Test
    void springErrorOutsideTheCatalogueKeepsItsStatusAndGainsTheExtensions() {
        var result = mvc.get().uri("/api/analyze").exchange();

        assertThat(result).hasStatus(405);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.requestId")
                .isEqualTo(result.getResponse().getHeader("X-Request-Id"));
        assertThat(result).bodyJson().extractingPath("$.retryable").isEqualTo(false);
    }

    private MvcTestResult analyzeText() {
        return mvc.post()
                .uri("/api/analyze")
                .multipart()
                .param("text", DOCUMENT_SENTENCE)
                .exchange();
    }
}
