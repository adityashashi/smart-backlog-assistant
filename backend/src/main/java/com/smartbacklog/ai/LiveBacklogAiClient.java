package com.smartbacklog.ai;

import static com.smartbacklog.model.ProblemType.*;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonArray;
import com.anthropic.core.JsonObject;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.*;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.*;
import com.smartbacklog.config.AppProperties;
import com.smartbacklog.model.AppException;
import com.smartbacklog.model.BacklogResult;
import com.smartbacklog.model.TokenUsage;
import java.io.InterruptedIOException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;

/** The one live model call (SDD §7.3) and its response and error mapping (SDD §7.4). */
public final class LiveBacklogAiClient implements BacklogAiClient, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(LiveBacklogAiClient.class);

    private final AnthropicClient client;
    private final AppProperties.Ai ai;
    // Structured outputs, not tool use: Opus 5.5 rejects a forced tool_choice, and the model gets no tools at all.
    private final StructuredOutputConfig<BacklogResult> outputType;
    private final BetaOutputConfig outputConfig;

    public LiveBacklogAiClient(AnthropicClient client, AppProperties props) {
        this.client = client;
        this.ai = props.ai();
        this.outputType = StructuredOutputConfig.<BacklogResult>builder()
                .effort(effort(ai.effort()))
                .format(BacklogResult.class)
                .build();
        this.outputConfig = inDeclarationOrder(outputType.rawOutputConfig());
        log.debug("ai.output.schema format={}", outputConfig.format().orElse(null));
    }

    /** The client for {@code AiConfig}'s live branch; the SDK reads ANTHROPIC_API_KEY and ANTHROPIC_BASE_URL. */
    public static LiveBacklogAiClient fromEnv(AppProperties props) {
        return new LiveBacklogAiClient(
                AnthropicOkHttpClient.builder()
                        .fromEnv()
                        .maxRetries(props.ai().maxRetries()) // the SDK retries 408/409/429/5xx/IO with backoff
                        .timeout(props.ai().timeout())
                        .build(),
                props);
    }

    @Override
    public String mode() {
        return "live";
    }

    @Override
    public AiResponse analyze(AiRequest request) {
        log.info(
                "ai.call.start mode=live model={} effort={} maxTokens={} fallbacks={}",
                ai.model(),
                ai.effort(),
                ai.maxTokens(),
                ai.fallbacksEnabled());
        long start = System.nanoTime();
        try {
            var response = toResponse(client.beta().messages().create(params(request)));
            var u = response.usage();
            log.info(
                    "ai.call.done messageId={} servedBy={} stop={} fallbackUsed={} in={} out={} cacheWrite={}"
                            + " cacheRead={} ms={}",
                    response.messageId(),
                    response.model(),
                    response.stopReason(),
                    response.fallbackUsed(),
                    u.inputTokens(),
                    u.outputTokens(),
                    u.cacheCreationInputTokens(),
                    u.cacheReadInputTokens(),
                    millisSince(start));
            return response;
        } catch (AppException | AnthropicException e) {
            var mapped = e instanceof AnthropicException ae ? map(ae) : (AppException) e;
            var service = e instanceof AnthropicServiceException s ? s : null;
            // Class name only: an AnthropicInvalidDataException message carries the model's JSON.
            log.error(
                    "ai.call.failed type={} exception={} status={} anthropicRequestId={} ms={}",
                    mapped.type().slug(),
                    e.getClass().getSimpleName(),
                    service == null ? "-" : service.statusCode(),
                    service == null ? "-" : service.requestId().orElse("-"),
                    millisSince(start));
            throw mapped;
        } catch (RuntimeException e) {
            // The SDK's lazy parse can surface as a non-SDK exception (e.g. a Jackson error) whose message may
            // carry model JSON, so log the class only and report it as invalid output.
            log.error(
                    "ai.call.failed type={} exception={} status=- anthropicRequestId=- ms={}",
                    AI_OUTPUT_INVALID.slug(),
                    e.getClass().getSimpleName(),
                    millisSince(start));
            throw new AppException(AI_OUTPUT_INVALID, "The reply could not be parsed.");
        }
    }

    // Never sent: thinking (adaptive on Opus 5.5; disabling it is a 400), temperature/top_p/top_k (400 on API
    // 2026-10-21), an assistant prefill (400) and citations (incompatible with structured outputs).
    private StructuredMessageCreateParams<BacklogResult> params(AiRequest request) {
        var builder = MessageCreateParams.builder()
                .model(ai.model())
                .maxTokens(ai.maxTokens())
                // One ephemeral breakpoint; the system prompt is byte-identical on every call, so the cache hits.
                .systemOfBetaTextBlockParams(List.of(BetaTextBlockParam.builder()
                        .text(request.systemPrompt())
                        .cacheControl(BetaCacheControlEphemeral.builder().build())
                        .build()))
                .outputConfig(outputType) // binds the reply to BacklogResult
                .outputConfig(outputConfig) // same effort, schema in record order; the type binding stays
                .addUserMessage(request.userMessage());
        if (ai.fallbacksEnabled()) {
            // Server-side fallbacks are beta-only, which is why the whole call goes through client.beta().
            builder.fallbacksDefault().addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01);
        }
        return builder.build();
    }

    private AiResponse toResponse(StructuredMessage<BacklogResult> response) {
        // Stop reason first: on a refusal or truncation the text may not match the schema, so .text() would throw.
        var stop = response.stopReason();
        if (stop.filter(BetaStopReason.REFUSAL::equals).isPresent()) {
            String category = response.stopDetails()
                    .flatMap(BetaRefusalStopDetails::category)
                    .map(Object::toString)
                    .orElse("unspecified");
            throw new AppException(ANALYSIS_REFUSED, "The model declined to analyse this document.")
                    .with("refusalCategory", category);
        }
        // No retry with a higher limit: a doubled max_tokens risks the non-streaming timeout (SDD §7.4).
        if (stop.filter(BetaStopReason.MAX_TOKENS::equals).isPresent()) {
            throw new AppException(
                    AI_OUTPUT_TRUNCATED,
                    "The reply hit the " + ai.maxTokens() + "-token limit."
                            + " Use a shorter document or raise APP_AI_MAX_TOKENS.");
        }
        BacklogResult result = response.content().stream()
                .flatMap(block -> block.text().stream()) // read by type: Opus 5.5 replies start with thinking blocks
                .findFirst()
                .orElseThrow(() -> new AppException(AI_OUTPUT_INVALID, "The reply contained no text block."))
                .text();
        var u = response.usage();
        return new AiResponse(
                result,
                response.model().asString(),
                response.content().stream().anyMatch(block -> block.fallback().isPresent()),
                stop.map(Object::toString).orElse("unknown"),
                new TokenUsage(
                        u.inputTokens(),
                        u.outputTokens(),
                        u.cacheCreationInputTokens().orElse(0L),
                        u.cacheReadInputTokens().orElse(0L)),
                null,
                response.id());
    }

    private AppException map(AnthropicException e) {
        return switch (e) {
            case UnauthorizedException _, PermissionDeniedException _ ->
                new AppException(AI_AUTH_FAILED, "The AI API rejected the credentials. Check ANTHROPIC_API_KEY.");
            // apiMessage is the API's own text about our request, never document text.
            case BadRequestException _, NotFoundException _, UnprocessableEntityException _ ->
                new AppException(
                        AI_REQUEST_REJECTED,
                        "The AI API rejected the request: "
                                + ((AnthropicServiceException) e).apiMessage().orElse("no reason given"));
            case ContentTooLargeException _ ->
                new AppException(INPUT_TOO_LARGE, "The AI API rejected the request as too large (HTTP 413).");
            case RateLimitException r ->
                new AppException(AI_RATE_LIMITED, "The AI API is rate limiting requests.", retryAfter(r));
            case AnthropicServiceException s ->
                new AppException(AI_UNAVAILABLE, "The AI API answered HTTP " + s.statusCode() + ".");
            case AnthropicIoException io
            when timedOut(io) -> new AppException(AI_TIMEOUT, "The AI API did not answer within " + ai.timeout() + ".");
            case AnthropicIoException _ -> new AppException(AI_UNAVAILABLE, "The AI API could not be reached.");
            case AnthropicInvalidDataException _ ->
                new AppException(AI_OUTPUT_INVALID, "The reply did not match the expected output schema.");
            default -> new AppException(AI_UNAVAILABLE, "The AI call failed.");
        };
    }

    /** The SDK has no timeout exception: a timeout is an IO exception caused by an InterruptedIOException. */
    private static boolean timedOut(Throwable e) {
        return Stream.iterate(e, t -> t != null, Throwable::getCause)
                .limit(10)
                .anyMatch(InterruptedIOException.class::isInstance);
    }

    private static Integer retryAfter(RateLimitException e) {
        return e.headers().values("retry-after").stream()
                .filter(v -> v.matches("\\d{1,6}"))
                .map(Integer::valueOf)
                .findFirst()
                .orElse(null);
    }

    // Named constants, not Effort.of(value), which accepts any string: a typo must fail startup, not every request.
    private static BetaOutputConfig.Effort effort(String value) {
        return switch (value) {
            case "low" -> BetaOutputConfig.Effort.LOW;
            case "medium" -> BetaOutputConfig.Effort.MEDIUM;
            case "high" -> BetaOutputConfig.Effort.HIGH;
            case "xhigh" -> BetaOutputConfig.Effort.XHIGH;
            case "max" -> BetaOutputConfig.Effort.MAX;
            default ->
                throw new IllegalStateException("app.ai.effort must be one of low|medium|high|xhigh|max, got " + value);
        };
    }

    /**
     * The SDK's schema generator sorts properties alphabetically (stories before summary). D-15 needs the record
     * component order, so the model writes requirements and their quotes before the stories that cite them.
     */
    private static BetaOutputConfig inDeclarationOrder(BetaOutputConfig config) {
        var orders = new HashMap<Set<String>, List<String>>();
        collectOrders(BacklogResult.class, orders);
        // Via JSON: the generated schema is not readable through the typed schema() accessor.
        var format = (JsonObject) JsonValue.from(config.format().orElseThrow());
        var ordered = BetaJsonOutputFormat.Schema.builder()
                .additionalProperties(((JsonObject) reorder(format.values().get("schema"), orders)).values())
                .build();
        return config.toBuilder()
                .format(BetaJsonOutputFormat.builder().schema(ordered).build())
                .build();
    }

    /** Maps each result record's property-name set to its declaration order. */
    private static void collectOrders(Class<?> type, Map<Set<String>, List<String>> orders) {
        if (!type.isRecord()) return;
        var names = Arrays.stream(type.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
        if (orders.put(Set.copyOf(names), names) != null) return;
        for (var c : type.getRecordComponents()) {
            var element = c.getGenericType() instanceof ParameterizedType list
                    ? list.getActualTypeArguments()[0]
                    : c.getType();
            collectOrders((Class<?>) element, orders);
        }
    }

    private static JsonValue reorder(JsonValue node, Map<Set<String>, List<String>> orders) {
        if (node instanceof JsonArray array) {
            return JsonValue.from(
                    array.values().stream().map(v -> reorder(v, orders)).toList());
        }
        if (!(node instanceof JsonObject object)) return node;
        var out = new LinkedHashMap<String, JsonValue>();
        object.values().forEach((key, value) -> out.put(key, reorder(value, orders)));
        if (out.get("properties") instanceof JsonObject props
                && orders.get(props.values().keySet()) instanceof List<String> order) {
            var sorted = new LinkedHashMap<String, JsonValue>();
            order.forEach(name -> sorted.put(name, props.values().get(name)));
            out.put("properties", JsonValue.from(sorted));
            out.put("required", JsonValue.from(order));
        }
        return JsonValue.from(out);
    }

    private static long millisSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    @Override
    public void destroy() {
        client.close();
    }
}
