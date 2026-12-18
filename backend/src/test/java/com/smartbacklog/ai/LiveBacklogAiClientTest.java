package com.smartbacklog.ai;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.findAll;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.smartbacklog.TestData;
import com.smartbacklog.config.AppProperties;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.ProblemType;
import com.smartbacklog.model.TokenUsage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.util.unit.DataSize;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WireMockTest
@ExtendWith(OutputCaptureExtension.class)
class LiveBacklogAiClientTest {

    static final AiRequest REQUEST = new AiRequest("system prompt v1", "user message with the document", "ignored");

    private WireMockRuntimeInfo wm;
    private LiveBacklogAiClient client;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wm) {
        this.wm = wm;
    }

    @AfterEach
    void closeClient() {
        if (client != null) {
            client.destroy();
        }
    }

    @Test
    void parsesTheStructuredReplyAndSendsTheFixedRequestShape(CapturedOutput output) {
        stub(200, "messages-success.json");

        var response = client(true).analyze(REQUEST);

        assertThat(response.result()).isEqualTo(TestData.RESULT);
        assertThat(response.model()).isEqualTo("test-model");
        assertThat(response.fallbackUsed()).isFalse();
        assertThat(response.stopReason()).isEqualTo("end_turn");
        assertThat(response.usage()).isEqualTo(new TokenUsage(4210, 5876, 0, 2304));
        assertThat(response.mockFixture()).isNull();
        assertThat(response.messageId()).isEqualTo("msg_test_success");

        verify(postRequestedFor(urlPathEqualTo("/v1/messages"))
                .withHeader("Authorization", equalTo("Bearer sk-test-key"))
                .withHeader("anthropic-beta", containing("server-side-fallback-2026-07-01"))
                .withRequestBody(matchingJsonPath("$.model", equalTo("test-model")))
                .withRequestBody(matchingJsonPath("$.max_tokens", equalTo("16000")))
                .withRequestBody(matchingJsonPath("$.output_config.effort", equalTo("medium")))
                .withRequestBody(matchingJsonPath("$.output_config.format.type", equalTo("json_schema")))
                .withRequestBody(matchingJsonPath("$.system[0].text", equalTo(REQUEST.systemPrompt())))
                .withRequestBody(matchingJsonPath("$.system[0].cache_control"))
                .withRequestBody(matchingJsonPath("$.messages[0].role", equalTo("user")))
                .withRequestBody(matchingJsonPath("$.fallbacks", equalTo("default"))));
        var body = sentBody();
        assertThat(body.properties().stream().map(e -> e.getKey()))
                .doesNotContain("temperature", "top_p", "top_k", "thinking", "tools", "tool_choice");
        assertThat(body.get("messages").size())
                .as("one user turn, no assistant prefill")
                .isEqualTo(1);
        assertThat(output)
                .contains("ai.call.done")
                .doesNotContain(REQUEST.userMessage())
                .doesNotContain(REQUEST.systemPrompt());
    }

    @Test
    void omitsFallbacksWhenDisabled() {
        stub(200, "messages-success.json");

        client(false).analyze(REQUEST);

        assertThat(sentBody().has("fallbacks")).isFalse();
        var beta = findAll(postRequestedFor(urlPathEqualTo("/v1/messages")))
                .getFirst()
                .getHeader("anthropic-beta");
        assertThat(beta).doesNotContain("server-side-fallback");
    }

    @Test
    void refusalBecomesAnalysisRefusedWithItsCategory() {
        stub(200, "messages-refusal.json");

        var e = failure();

        assertThat(e.type()).isEqualTo(ProblemType.ANALYSIS_REFUSED);
        assertThat(e.properties()).containsEntry("refusalCategory", "cyber");
    }

    @Test
    void maxTokensBecomesTruncatedNamingTheLimit() {
        stub(200, "messages-max-tokens.json");

        var e = failure();

        assertThat(e.type()).isEqualTo(ProblemType.AI_OUTPUT_TRUNCATED);
        assertThat(e.detail()).contains("16000");
    }

    @Test
    void schemaMismatchBecomesOutputInvalidAndNeverLogsTheModelJson(CapturedOutput output) {
        stub(200, "messages-invalid-schema.json");

        var e = failure();

        assertThat(e.type()).isEqualTo(ProblemType.AI_OUTPUT_INVALID);
        assertThat(e.detail()).doesNotContain("MANDATORY");
        assertThat(output)
                .contains("ai.call.failed type=ai-output-invalid exception=AnthropicInvalidDataException")
                .doesNotContain("MANDATORY")
                .doesNotContain("Nobody owns the CSV column layout");
    }

    @Test
    void unauthorizedBecomesAuthFailed() {
        stub(401, "error-401.json");

        assertThat(failure().type()).isEqualTo(ProblemType.AI_AUTH_FAILED);
    }

    @Test
    void badRequestBecomesRequestRejectedWithTheApiMessage() {
        stub(400, "error-400.json");

        var e = failure();

        assertThat(e.type()).isEqualTo(ProblemType.AI_REQUEST_REJECTED);
        assertThat(e.detail()).contains("max_tokens: must be a positive integer");
    }

    @Test
    void rateLimitBecomesRateLimitedWithRetryAfter() {
        stubFor(post(urlPathEqualTo("/v1/messages"))
                .willReturn(aResponse()
                        .withStatus(429)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("retry-after", "7")
                        .withBody(fixture("error-429.json"))));

        var e = failure();

        assertThat(e.type()).isEqualTo(ProblemType.AI_RATE_LIMITED);
        assertThat(e.retryAfterSeconds()).isEqualTo(7);
    }

    @Test
    void serverErrorBecomesUnavailableAndLogsStatusAndRequestId(CapturedOutput output) {
        stubFor(post(urlPathEqualTo("/v1/messages"))
                .willReturn(aResponse()
                        .withStatus(500)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("request-id", "req_test")
                        .withBody(fixture("error-500.json"))));

        assertThat(failure().type()).isEqualTo(ProblemType.AI_UNAVAILABLE);
        assertThat(output)
                .contains("ai.call.failed type=ai-unavailable exception=InternalServerException status=500"
                        + " anthropicRequestId=req_test");
    }

    @Test
    void malformedBodyBecomesOutputInvalid() {
        stubFor(post(urlPathEqualTo("/v1/messages"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{not json")));

        assertThat(failure().type()).isEqualTo(ProblemType.AI_OUTPUT_INVALID);
    }

    // The SDD §7.4 rows not covered above; the body is irrelevant, the SDK picks the exception by status.
    static Stream<Arguments> otherFailures() {
        return Stream.of(
                arguments("403", error(403), ProblemType.AI_AUTH_FAILED),
                arguments("404", error(404), ProblemType.AI_REQUEST_REJECTED),
                arguments("422", error(422), ProblemType.AI_REQUEST_REJECTED),
                arguments("413", error(413), ProblemType.INPUT_TOO_LARGE),
                arguments(
                        "connection reset",
                        aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER),
                        ProblemType.AI_UNAVAILABLE));
    }

    @ParameterizedTest(name = "{0} -> {2}")
    @MethodSource("otherFailures")
    void mapsTheRemainingFailuresPerTheSddTable(String label, ResponseDefinitionBuilder reply, ProblemType expected) {
        stubFor(post(urlPathEqualTo("/v1/messages")).willReturn(reply));

        assertThat(failure().type()).isEqualTo(expected);
    }

    @Test
    void anUnexpectedRuntimeExceptionBecomesOutputInvalidAndLogsOnlyItsClass(CapturedOutput output) {
        var sdk = mock(AnthropicClient.class);
        when(sdk.beta()).thenThrow(new IllegalArgumentException("{\"overview\":\"model text\"}"));

        var e = catchThrowableOfType(
                AppException.class, () -> new LiveBacklogAiClient(sdk, props("medium", true)).analyze(REQUEST));

        assertThat(e.type()).isEqualTo(ProblemType.AI_OUTPUT_INVALID);
        assertThat(output)
                .contains("ai.call.failed type=ai-output-invalid exception=IllegalArgumentException")
                .doesNotContain("model text");
    }

    @Test
    void slowReplyBeyondTheTimeoutBecomesAiTimeout() {
        stubFor(post(urlPathEqualTo("/v1/messages"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(fixture("messages-success.json"))
                        .withFixedDelay(3000)));

        assertThat(failure().type()).isEqualTo(ProblemType.AI_TIMEOUT);
    }

    @Test
    void unknownEffortFailsAtStartup() {
        var sdk = mock(AnthropicClient.class);

        assertThatIllegalStateException()
                .isThrownBy(() -> new LiveBacklogAiClient(sdk, props("extreme", true)))
                .withMessageContaining("app.ai.effort");
    }

    @Test
    void closesTheSdkClientOnShutdown() {
        var sdk = mock(AnthropicClient.class);

        new LiveBacklogAiClient(sdk, props("medium", true)).destroy();

        org.mockito.Mockito.verify(sdk).close();
    }

    private LiveBacklogAiClient client(boolean fallbacks) {
        return client(wm, props("medium", fallbacks));
    }

    private LiveBacklogAiClient client(WireMockRuntimeInfo wm, AppProperties props) {
        AnthropicClient sdk = AnthropicOkHttpClient.builder()
                .baseUrl(wm.getHttpBaseUrl())
                .apiKey("sk-test-key")
                .maxRetries(0)
                .timeout(props.ai().timeout())
                .build();
        client = new LiveBacklogAiClient(sdk, props);
        return client;
    }

    private AppException failure() {
        return catchThrowableOfType(AppException.class, () -> client(true).analyze(REQUEST));
    }

    static AppProperties props(String effort, boolean fallbacks) {
        var price = new AppProperties.Price(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE);
        var ai = new AppProperties.Ai(
                "live", "test-model", effort, 16000, Duration.ofSeconds(1), 0, fallbacks, "v1", price);
        var limits = new AppProperties.Limits(DataSize.ofMegabytes(5), DataSize.ofMegabytes(1), 150_000, 200);
        return new AppProperties(ai, limits, "samples");
    }

    static ResponseDefinitionBuilder error(int status) {
        return aResponse()
                .withStatus(status)
                .withHeader("Content-Type", "application/json")
                .withBody(fixture("error-400.json"));
    }

    static void stub(int status, String fixture) {
        stubFor(post(urlPathEqualTo("/v1/messages"))
                .willReturn(aResponse()
                        .withStatus(status)
                        .withHeader("Content-Type", "application/json")
                        .withBody(fixture(fixture))));
    }

    static String fixture(String name) {
        try (var in = LiveBacklogAiClientTest.class.getResourceAsStream("/fixtures/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static JsonNode sentBody() {
        var requests = findAll(postRequestedFor(urlPathEqualTo("/v1/messages")));
        assertThat(requests).hasSize(1);
        return JsonMapper.builder().build().readTree(requests.getFirst().getBodyAsString());
    }
}
