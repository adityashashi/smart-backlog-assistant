# 01 — Anthropic Java SDK research

Researched 2026-12-18 for the Smart Backlog Assistant (Spring Boot backend, decisions D-02, D-05, D-06, D-07 in `00-decisions.md`).
Every Java identifier below comes from the Claude API skill bundle, the official Java SDK docs page, or the SDK source at `anthropics/anthropic-sdk-java` commit `f75a317` (tag 3.24.0, 2026-12-16). The **[src]** tag marks names checked in the SDK source. **[skill]** marks names from the skill bundle. **[docs]** marks names from platform.claude.com.

Two facts change several answers below:

- **SDK 3.x speaks API version `2026-10-21`** (Java 3.0.0 was the first release to send it by default). On that version, `temperature`, `top_p` and `top_k` return a 400 on every model. The SDK sends the key as `Authorization: Bearer <key>`, not `x-api-key` (`internal/core/http/StaticAuthHeaders.kt` [src]). This matters when you write WireMock matchers.
- **Opus 5.5 rejects forced tool use** (`tool_choice` `any`/`tool` returns a 400). So the old "force a tool call to get JSON" trick is gone, and structured outputs is the natural fit.

---

## 1. Coordinates, latest version, Java baseline

- **Latest release: `com.anthropic:anthropic-java:3.24.0`.** Maven Central `maven-metadata.xml` shows `<release>3.24.0</release>`, last updated 2026-12-16. The GitHub README and the docs page pin the same version. (The skill bundle's README still shows 3.3.0, which is stale.)
- **Minimum Java: 8.** README: "Java 8+". The build uses `options.release.set(8)` and `jvmTarget = JVM_1_8`. Spring Boot's own baseline is higher, so the SDK never limits our choice of LTS.
- `anthropic-java` is an umbrella artifact. It pulls in `anthropic-java-client-okhttp`, which pulls in `anthropic-java-core`.

```xml
<dependency>
  <groupId>com.anthropic</groupId>
  <artifactId>anthropic-java</artifactId>
  <version>3.24.0</version>
</dependency>
```

```kotlin
implementation("com.anthropic:anthropic-java:3.24.0")
```

Transitive dependencies (from the 3.24.0 POMs) that matter for §10: `okhttp 4.12.0` (runtime), `kotlin-stdlib-jdk8 1.9.0`, `kotlin-reflect`, Jackson `2.18.13` (core, databind, jdk8, jsr310, `jackson-module-kotlin`), victools `jsonschema-generator 4.38.0` (+ jackson and swagger-2 modules, used for class-to-schema generation), `swagger-annotations 2.2.50`, `opentelemetry-api 1.62.0`.

**Recommendation:** Pin `com.anthropic:anthropic-java:3.24.0` with Maven, and keep the version in one property so it is easy to bump.

## 2. Client construction, configuration, Spring bean

**Construction** ([docs] Java SDK page, [skill] `java/claude-api/README.md`):

```java
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;

AnthropicClient client = AnthropicOkHttpClient.fromEnv();            // ANTHROPIC_API_KEY / ANTHROPIC_AUTH_TOKEN / ANTHROPIC_BASE_URL
AnthropicClient client2 = AnthropicOkHttpClient.builder()
    .fromEnv()                       // read the env first, then override
    .maxRetries(2)                   // default 2 (3 attempts in all)
    .timeout(Duration.ofMinutes(5))  // whole-request timeout (Timeout.request); default 10 min
    .build();
```

- **Environment variables:** `ANTHROPIC_API_KEY`, `ANTHROPIC_AUTH_TOKEN` and `ANTHROPIC_BASE_URL`. Each has a matching system property (`anthropic.apiKey`, `anthropic.authToken`, `anthropic.baseUrl`), and the system property wins. Default base URL: `https://api.anthropic.com`. `ANTHROPIC_LOG=info|debug` turns on SDK logging. [docs]
- **Builder methods** [src] `AnthropicOkHttpClient.Builder`: `apiKey`, `authToken`, `baseUrl`, `timeout(Duration)`, `timeout(Timeout)`, `maxRetries(int)`, `logLevel(LogLevel)`, `addInterceptor`, `checkJacksonVersionCompatibility(boolean)`, `jsonMapper`, `putHeader`, `responseValidation(boolean)`.
- **Timeout defaults** [src] `com.anthropic.core.Timeout`: connect 1 min; request 10 min; read and write default to the request value. A stream that has opened uses a 5-minute idle read timeout. Per-request override: `client.messages().create(params, RequestOptions.builder().timeout(Duration.ofSeconds(30)).build())` [docs].
- `client.withOptions(b -> b.maxRetries(4))` derives a client that shares the same pools [docs].
- **Use one client per application.** The docs say: "Don't create more than one client in the same application. Each client has a connection pool and thread pools." `AnthropicClient.close()` exists but deliberately does not implement `AutoCloseable` [src].
- Building a client with no credential does not fail; the API answers 401 [docs]. Even so, in mock mode we should not build one at all.

**Spring bean.** The SDK does not ship a Spring starter. This is plain Spring wiring around the SDK calls above:

```java
@Configuration
class AnthropicConfig {
    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "backlog.ai.mode", havingValue = "live")
    AnthropicClient anthropicClient(@Value("${backlog.ai.timeout:PT5M}") Duration timeout) {
        return AnthropicOkHttpClient.builder()
            .fromEnv()            // ANTHROPIC_API_KEY from env; never from application.yml
            .maxRetries(2)
            .timeout(timeout)
            .build();
    }
}
```

Put the SDK behind our own interface, for example `BacklogAnalyzer analyze(input) -> BacklogResult`. Give it two beans: `ClaudeBacklogAnalyzer` (uses `AnthropicClient`) and `MockBacklogAnalyzer` (canned JSON, D-07). Select one with the same property, or with "API key present".

**Recommendation:** Register one `AnthropicClient` bean built with `builder().fromEnv().maxRetries(2).timeout(PT5M)`, create it only in live mode, and hide it behind a project-owned interface so mock mode never touches the SDK.

## 3. Basic `messages().create(...)` and what Opus 5.5 accepts or rejects

```java
import com.anthropic.models.messages.*;

MessageCreateParams params = MessageCreateParams.builder()
    .model("claude-opus-5-5")            // or Model.CLAUDE_OPUS_5_5 (constant exists in 3.24.0 [src])
    .maxTokens(16000L)
    .system("You are a senior product owner ...")   // .system(String); use systemOfTextBlockParams for cache_control (§7)
    .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.MEDIUM).build())
    .addUserMessage("...")
    .build();
Message response = client.messages().create(params);
```

Notes [skill] `java/claude-api/README.md`:

- Effort is nested in `OutputConfig`. "There is NO `.effort()` directly on `MessageCreateParams.Builder`." The values are `LOW`, `MEDIUM`, `HIGH`, `XHIGH` and `MAX`.
- Adaptive thinking uses `.thinking(ThinkingConfigAdaptive.builder().display(ThinkingConfigAdaptive.Display.SUMMARIZED).build())`. On Opus 5.5 you can simply omit `.thinking(...)`, which is the same as adaptive.

**Opus 5.5 rules** ([skill] `shared/model-migration.md` → "Migrating to Claude Opus 5.5", `shared/error-codes.md`):

| Item | Opus 5.5 behaviour |
|---|---|
| Thinking | Always on. `ThinkingConfigDisabled` and `ThinkingConfigEnabled`/`budgetTokens` return **400 at every effort** (`"thinking.type.disabled" is not supported for this model...`). Omit `thinking` or send adaptive. |
| Effort | **The default is `medium`** (Opus 5's default was `high`). Set it explicitly. Changing top-level effort between requests invalidates the prompt cache. |
| `max_tokens` | Thinking counts toward it, even though under the default `display: "omitted"` the thinking text comes back empty. Size it for thinking plus the reply. |
| Response shape | Content can start with one or more `thinking` blocks. **Read blocks by type, not by position.** |
| `temperature` / `top_p` / `top_k` | Removed on this model (400). They also return 400 on API version `2026-10-21` for every model. Do not send them. |
| Prefill (last message from `assistant`) | Not supported. Use structured outputs instead (`shared/model-migration.md` → "Prefill replacement"). |
| `tool_choice` `any` / `tool` | **400** `tool_choice: type "tool" and "any" are not supported for this model.` Only `auto` and `none` work. |
| Prompt cache minimum | 512 tokens. |
| Price | $4 / $20 per MTok in/out; cache reads $0.20; 5-minute cache writes $5. |

**Recommendation:** Send `model`, `maxTokens`, `system`, explicit `effort` = `MEDIUM`, and the user content. Send no `thinking`, no sampling parameters and no prefill. Read response blocks by type.

## 4. Structured outputs in Java

**The SDK has a class-based helper**, documented in [skill] `java/claude-api/tool-use.md` § Structured Output, the structured outputs docs page "Java" tab, and the SDK examples `StructuredOutputsExample` and `StructuredOutputsOutputConfigExample`. There is no separate `parse()` method. Passing a `Class<T>` to `outputConfig(...)` turns the builder into a `StructuredMessageCreateParams<T>`. `create()` then returns a `StructuredMessage<T>`, whose text blocks deserialize to `T`.

```java
import com.anthropic.models.messages.*;   // MessageCreateParams, StructuredMessageCreateParams, StructuredMessage, StructuredOutputConfig, OutputConfig
import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import io.swagger.v3.oas.annotations.media.ArraySchema;

public static class BacklogResult {                 // top-level or static nested: Jackson must instantiate it
    @JsonPropertyDescription("3-6 bullet summary of key requirements")
    public List<String> keyRequirements;
    @ArraySchema(minItems = 1)
    public List<UserStory> stories;
}

StructuredMessageCreateParams<BacklogResult> params = MessageCreateParams.builder()
    .model("claude-opus-5-5")
    .maxTokens(16000L)
    .system(SYSTEM_PROMPT)
    .outputConfig(StructuredOutputConfig.<BacklogResult>builder()   // effort + schema together
        .effort(OutputConfig.Effort.MEDIUM)
        .format(BacklogResult.class)
        .build())
    .addUserMessage(userPrompt)
    .build();

StructuredMessage<BacklogResult> response = client.messages().create(params);
BacklogResult result = response.content().stream()
    .flatMap(block -> block.text().stream())        // skips thinking blocks
    .findFirst().orElseThrow()
    .text();                                         // typed T
```

`.outputConfig(BacklogResult.class)` is the shorter form when you set no other `OutputConfig` field. Manual-schema path: `OutputConfig.builder().format(JsonOutputFormat.builder().schema(JsonOutputFormat.Schema.builder().putAdditionalProperty(...).build()).build())` (`StructuredOutputsRawExample` [src]).

**How the Java helper behaves** ([docs] structured outputs page, Java tab; [src] `core/StructuredOutputs.kt`):

- The schema is derived with victools (`OptionPreset.PLAIN_JSON`, `FORBIDDEN_ADDITIONAL_PROPERTIES_BY_DEFAULT`). It includes public fields and public getters.
- **Every property is marked required** (`withRequiredCheck { true }`), even with `@JsonProperty(required = false)`.
- Supported annotations: `@JsonClassDescription`, `@JsonPropertyDescription`, `@JsonIgnore`, `@JsonProperty`, and Swagger `@Schema` / `@ArraySchema`.
- **A `Map` field is an error in Java.** It yields an empty `properties`. Model link maps as `List<Link{targetId, relation}>` instead.
- The schema is checked locally before sending (`JsonSchemaLocalValidation.YES`). `JsonSchemaLocalValidation.NO` opts out.
- Unsupported constraints are **rejected, not stripped**. Python and TypeScript strip them; Java does not. That includes `minimum`/`maximum`, `minLength`/`maxLength` and recursive schemas ([skill] `shared/tool-use-concepts.md` § JSON Schema Limitations).
- Parsing is lazy. A bad payload throws `AnthropicInvalidDataException("Error parsing JSON: <json>")`. **The message includes the model's JSON, so do not log the message verbatim if inputs are sensitive.**
- The SDK's internal `ObjectMapper` uses Jackson defaults: case-sensitive enums, fail on unknown properties.
- Records: the SDK error text says "top-level class, a static nested class, or a record", and the skill README example uses records. The SDK examples use static classes with public fields. Records are therefore **likely fine but UNVERIFIED for schema generation**. Static classes are the safe choice.

**Limits and gotchas** ([docs] structured outputs page):

- At most 24 optional parameters and 16 union-typed parameters across all strict schemas. A schema that is too large gets 400 "Schema is too complex for compilation". Nullable fields (`Optional<>`, `@Nullable`) count as unions, so keep them few.
- The first use of a schema pays a grammar-compile latency. The compiled grammar is then cached for 24 hours.
- The format adds a hidden system prompt, which costs some input tokens. Changing the format invalidates the prompt cache.
- **Enum casing is not guaranteed.** Example: `"Conversation Topic 3"` can come back for `"Conversation topic 3"`. Use single-token values such as `MUST`, `SHOULD`, `COULD`, `WONT` and `FEATURE`. Also catch `AnthropicInvalidDataException`, or map to `String` and normalise. Whether a Java `enum` field produces a schema `enum` of the constant names is **UNVERIFIED**. Log the generated schema once with `params.outputConfig()` to check.
- `stop_reason: "refusal"` or `"max_tokens"` means the output may not match the schema. Check `stopReason()` **before** calling `.text()` (§6).
- **Incompatible with citations** (400) and with prefill. So we cannot combine `output_config.format` with `citations: {enabled: true}` on the document block. Source traceability has to be a schema field instead, for example `sourceQuote` per story.

### 4.1 Reordering the generated schema (verified against 3.24.0)

The helper's schema lists properties alphabetically (SDD §17.2), so `LiveBacklogAiClient` rebuilds it in record
component order. Each call was checked with `javap` on `anthropic-java-core-3.24.0.jar` (no sources jar is
published to the cache; the class files name their Kotlin source):

| Call | Class (source file) |
|---|---|
| `StructuredOutputConfig<T>.rawOutputConfig()` → `BetaOutputConfig` | `com.anthropic.models.beta.messages.StructuredOutputConfig` (`StructuredOutputConfig.kt`) |
| `BetaOutputConfig.format()` → `Optional<BetaJsonOutputFormat>`; `toBuilder()`; `Builder.format(BetaJsonOutputFormat)` | `com.anthropic.models.beta.messages.BetaOutputConfig` (`BetaOutputConfig.kt`) |
| `BetaJsonOutputFormat.builder().schema(Schema)`; `Schema.builder().additionalProperties(Map<String, ? extends JsonValue>)` | `com.anthropic.models.beta.messages.BetaJsonOutputFormat` and `$Schema$Builder` (`BetaJsonOutputFormat.kt`) |
| `JsonValue.from(Object)`; `JsonObject.values()` → `Map<String, JsonValue>`; `JsonArray.values()` → `List<JsonValue>` | `com.anthropic.core.JsonValue`, `JsonObject`, `JsonArray` (`Values.kt`) |
| `StructuredMessageCreateParams.Builder<T>.outputConfig(BetaOutputConfig)` (keeps the `T` binding) | `com.anthropic.models.beta.messages.StructuredMessageCreateParams$Builder` |
| `BetaOutputConfig.Effort.LOW`, `MEDIUM`, `HIGH`, `XHIGH`, `MAX` (and `of(String)`, which accepts anything) | `BetaOutputConfig$Effort` (`BetaOutputConfig.kt`) |

**Structured outputs vs. tool use with `strict: true`:**

| | `output_config.format` (JSON outputs) | Tool + `strict: true` |
|---|---|---|
| Opus 5.5 guarantee | Final text block is schema-valid (barring refusal or max_tokens) | Arguments are schema-valid **if** a call is made. Forcing a call (`tool_choice any/tool`) is a **400**, so with `auto` you must check a `tool_use` happened and retry ([skill] model-migration "Breaking change 2") |
| Java ergonomics | Typed `StructuredMessage<T>` from a POJO | Non-beta `Tool.InputSchema` is a hand-built `Map<String, JsonValue>`. The annotated-class tools are beta and tied to `BetaToolRunner` (an agent loop we don't need) |
| Fit | One-shot extraction, which is our use case | Agentic multi-tool flows |

The skill says outright: "if the forced call existed only to get JSON back, replace it with structured outputs (`output_config.format`)".

**Recommendation:** Use the class-based `outputConfig(StructuredOutputConfig.<BacklogResult>builder()...format(BacklogResult.class))` with static POJOs and single-token enum values. Do not use tool use. Add a `sourceQuote` string field instead of citations.

## 5. PDF input

**Native PDF block** ([skill] README § PDF / Document Input; [docs] pdf-support Java example; builders checked in `DocumentBlockParam.kt` [src]):

```java
import com.anthropic.models.messages.*;   // DocumentBlockParam, Base64PdfSource, PlainTextSource, ContentBlockParam, TextBlockParam

String pdfBase64 = Base64.getEncoder().encodeToString(Files.readAllBytes(path));
DocumentBlockParam doc = DocumentBlockParam.builder()
    .source(Base64PdfSource.builder().data(pdfBase64).build())   // media_type/type default to application/pdf / base64
    .title("requirements.pdf")                                    // optional; also .context(String), .cacheControl(...)
    .build();

MessageCreateParams.builder()
    .addUserMessageOfContentBlockParams(List.of(
        ContentBlockParam.ofDocument(doc),
        ContentBlockParam.ofText(TextBlockParam.builder().text("Extract user stories ...").build())));
```

- **A plain-text document source exists.** `PlainTextSource.builder().data(text).build()` defaults to `type: "text"`, `media_type: "text/plain"` [src]. Pass it to `DocumentBlockParam.builder().source(...)`. `DocumentBlockParam.Builder` also accepts `UrlPdfSource`, `ContentBlockSource` and `FileDocumentSource` (Files API). Beta equivalents: `BetaRequestDocumentBlock`, `BetaBase64PdfSource`, `BetaPlainTextSource`, and `BetaContentBlockParam.ofDocument(...)` [src].
- **Limits** ([docs] pdf-support): request at most 128 MB on the first-party API; at most 600 pages (100 if the context window is under 1M; Opus 5.5 has 1M); no password or encryption. Both limits apply to the whole request.
- **Cost:** each page is sent as **extracted text plus a page image**. Text runs about 1,500–3,000 tokens per page, plus up to 1,568 image tokens per page. Under API version `2026-10-21`, documents must go in `user` messages, never `assistant` messages.

**Native PDF vs. local PDFBox extraction:**

| Criterion | Native `Base64PdfSource` | PDFBox → text → `PlainTextSource` or plain text |
|---|---|---|
| Cost / tokens | Text **plus** up to 1,568 image tokens per page. For a text-heavy requirements doc that is roughly 35–50% more input (estimate) | Text tokens only |
| Fidelity | Best. Sees tables, diagrams and scanned pages | Loses layout and images; fails on scanned PDFs (empty text) |
| Mock mode (D-07) | Mock can't show anything about the document | Extraction runs offline and deterministically, so the mock pipeline still exercises it |
| "Show the process" (brief §4) | Opaque | We can log "PDF: 7 pages → 12,345 chars extracted" and show a preview, which is visible evidence of a pipeline stage |
| Code size | Smallest (no extra dependency) | +1 dependency (PDFBox; version is in another research file), ~10 LOC |
| Testability | Needs network to check what Claude "saw" | Unit-testable extraction on the sample PDFs |

**Recommendation:** Extract text locally with PDFBox and send it as a `PlainTextSource` document (or a fenced text block). If extraction returns almost no text (a scanned PDF), fall back to a native `Base64PdfSource` block and log that choice.

## 6. Error handling, retries, stop reasons, fallbacks

**Exception hierarchy** (package `com.anthropic.errors`, superclasses read from the source [src]; status mapping from [skill] `shared/error-codes.md`). All exceptions are unchecked (`AnthropicException extends RuntimeException`):

```
AnthropicException
├── AnthropicServiceException (abstract; statusCode(), headers(), body(), requestId(), errorType()/type(), apiMessage(), errorCode())
│   ├── BadRequestException            400   (bad params, "prompt is too long", schema too complex)
│   ├── UnauthorizedException          401
│   ├── PaymentRequiredException       402
│   ├── PermissionDeniedException      403
│   ├── NotFoundException              404   (bad model id)
│   ├── RequestTimeoutException        408
│   ├── ConflictException              409
│   ├── ContentTooLargeException       413
│   ├── UnprocessableEntityException   422
│   ├── RateLimitException             429
│   ├── InternalServerException        5xx
│   │   ├── ServiceUnavailableException, GatewayTimeoutException, NotImplementedException
│   │   └── OverloadedException        529
│   ├── SseException                   (error inside a stream)
│   └── UnexpectedStatusCodeException
├── AnthropicIoException                (network failure AND client-side timeouts: OkHttp IOException is wrapped)
├── AnthropicInvalidDataException       (unexpected/invalid response JSON, incl. structured-output parse failure)
└── AnthropicRetryableException, NoCredentialsException, CredentialResolutionException, ...
```

A Java exception for client timeouts specifically: **none.** A timeout surfaces as `AnthropicIoException` wrapping an `InterruptedIOException`/`SocketTimeoutException` (`Call.toIoException` in `OkHttpClient.kt` [src]).

**Automatic retries** ([docs] § Retries; `ClientOptions.maxRetries` KDoc [src]): connection errors and timeouts, 408, 409, 429 and 5xx (which includes 529). Up to `maxRetries` (default 2), with exponential backoff. The SDK honours `retry-after` and `x-should-retry`. It does **not** retry 400, 401, 403, 404, 413 or 422. A 429 for a hit monthly spend cap has no `retry-after` and keeps failing.

```java
try { ... }
catch (BadRequestException e)        { /* 400: our bug or input too large -> 422/400 to UI with e.apiMessage() */ }
catch (UnauthorizedException e)      { /* 401: bad key -> tell user to check ANTHROPIC_API_KEY */ }
catch (RateLimitException e)         { /* 429 after SDK retries -> 503 + retry-after: e.headers().values("retry-after") */ }
catch (InternalServerException e)    { /* 5xx/529 after retries -> 502/503 */ }
catch (AnthropicServiceException e)  { /* any other HTTP error; log e.statusCode(), e.requestId() */ }
catch (AnthropicIoException e)       { /* network/timeout after retries */ }
catch (AnthropicInvalidDataException e) { /* schema-mismatch JSON; do not log message verbatim */ }
```

**Stop reasons.** Check these **before** reading `.text()`. `StopReason` constants [src]: `END_TURN`, `MAX_TOKENS`, `STOP_SEQUENCE`, `TOOL_USE`, `PAUSE_TURN`, `REFUSAL`, plus `MODEL_CONTEXT_WINDOW_EXCEEDED` in `Known`.

```java
StopReason reason = response.stopReason().orElse(null);
if (StopReason.REFUSAL.equals(reason)) {
    String category = response.stopDetails()
        .flatMap(d -> d.category()).map(Object::toString).orElse("unspecified");  // informational only; can be null
    throw new AnalysisRefusedException(category);
}
if (StopReason.MAX_TOKENS.equals(reason)) {
    throw new OutputTruncatedException();   // JSON likely incomplete; suggest smaller input or raise maxTokens
}
```

- `refusal` comes back as HTTP **200**. **Branch on `stop_reason`, never on `stop_details`.** `stop_details` can be null, and `explanation` is optional. Content may be empty (declined before output) or partial. The categories are `RefusalStopDetails.Category` `CYBER`, `BIO`, `FRONTIER_LLM`, `REASONING_EXTRACTION`, `GENERAL_HARMS`, `CRYPTANALYSIS` [src]. Do not add a schema field like "reasoning" or "step-by-step thinking": it invites `reasoning_extraction` declines. Ask for a short rationale instead.
- On a refusal or `max_tokens`, the structured output may not match the schema, so never call `.text()` first.

**Server-side fallbacks on Opus 5.5** ([skill] model-migration → "Safeguards" and "`refusal` stop reason"). The skill says: "Retry on another model with server-side fallbacks — `fallbacks: "default"` under beta `server-side-fallback-2026-07-01` ... **Ship the opt-in from day one**."

- Fallbacks trigger on policy declines only. Rate limits and 5xx are returned as-is.
- They work on the Claude API, Claude Platform on AWS and Google Cloud (Anthropic managed). They do not work on Bedrock, Vertex or Foundry, and the Batches API rejects them.
- `reasoning_extraction` declines are never retried on a fallback model.
- The fallback model runs without Opus 5.5's thinking blocks, which doesn't matter for our single-turn call.
- How to tell a fallback ran: a `fallback` content block marks the switch, and `usage.iterations` holds a `fallback_message` entry. Top-level `model` names the model that actually answered.

**The Java SDK supports this with typed methods, no raw body property needed**, but only on the **beta** builder. `MessageCreateParams.Builder.fallbacksDefault()` and `fallbacksOfFallbackParams(...)` exist in `com.anthropic.models.beta.messages` [src]. The beta `StructuredMessageCreateParams.Builder` also has `fallbacksDefault()` [src]. The header constant is `AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01` (used in `FallbacksExample.java`):

```java
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.MessageCreateParams;          // beta package!
import com.anthropic.models.beta.messages.StructuredMessageCreateParams;
import com.anthropic.models.beta.messages.StructuredMessage;
import com.anthropic.models.beta.messages.StructuredOutputConfig;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;

StructuredMessageCreateParams<BacklogResult> params = MessageCreateParams.builder()
    .model("claude-opus-5-5")
    .maxTokens(16000L)
    .system(SYSTEM_PROMPT)
    .outputConfig(StructuredOutputConfig.<BacklogResult>builder()
        .effort(BetaOutputConfig.Effort.MEDIUM)
        .format(BacklogResult.class)
        .build())
    .fallbacksDefault()                                         // "fallbacks": "default"
    .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
    .addUserMessage(userPrompt)
    .build();

StructuredMessage<BacklogResult> response = client.beta().messages().create(params);
boolean fellBack = response.content().stream().anyMatch(b -> b.fallback().isPresent());
log.info("served by {}", response.model().asString());
// refusal check: BetaStopReason.REFUSAL.equals(response.stopReason().orElse(null)); details: response.stopDetails() (BetaRefusalStopDetails)
```

Caveat: the beta structured builder **auto-adds the header `structured-outputs-2025-12-15`** when you call `outputConfig(...)` (`StructuredMessageCreateParams.kt` [src]). Whether the live API accepts that header next to `server-side-fallback-2026-07-01` is **UNVERIFIED**; check with one live smoke request. If you need to stay on the GA path, the same request can be sent with escape hatches the docs list ([docs] § Undocumented parameters): `.putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01")` and `.putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))` on the non-beta `StructuredMessageCreateParams.Builder` (both methods exist [src]). That route is **UNVERIFIED live**, and you lose typed `fallback` blocks.

**Recommendation:** Catch the typed exceptions most-specific-first and map them to HTTP statuses. Rely on the SDK for retrying 429, 5xx and network errors (`maxRetries` 2). Check `stopReason()` for `REFUSAL` and `MAX_TOKENS` before parsing. Make the live call on the beta path with `fallbacksDefault()` + `SERVER_SIDE_FALLBACK_2026_07_01`, and verify it once live.

## 7. Usage reporting and prompt caching

**Usage fields** ([skill] README; [src] `Usage.kt`, `BetaUsage.kt`): `inputTokens()`, `outputTokens()`, `cacheCreationInputTokens()` (Optional), `cacheReadInputTokens()` (Optional), `outputTokensDetails().thinkingTokens()` (Optional wrapper), `serviceTier()`, and on beta `iterations()` (per-attempt usage when a fallback ran). Request id: `client.messages().withRawResponse().create(params).requestId()` [docs], or `e.requestId()` on errors.

```java
var u = response.usage();
log.info("claude model={} stop={} in={} out={} thinking={} cacheWrite={} cacheRead={}",
    response.model().asString(), response.stopReason().map(Object::toString).orElse("?"),
    u.inputTokens(), u.outputTokens(),
    u.outputTokensDetails().map(d -> d.thinkingTokens()).orElse(0L),
    u.cacheCreationInputTokens().orElse(0L), u.cacheReadInputTokens().orElse(0L));
```

**Prompt caching** ([skill] `shared/prompt-caching.md`, README § Prompt Caching):

- The minimum cacheable prefix on Opus 5.5 is **512 tokens**. A shorter prefix silently doesn't cache: `cache_creation_input_tokens: 0`, no error.
- Render order is tools → system → messages. A breakpoint on the last system block caches everything before it.
- Writes cost 1.25× (5-minute TTL) or 2× (1-hour TTL). Reads on Opus 5.5 cost 0.05× ($0.20/MTok). With a 5-minute TTL, two requests already break even.
- Changing the `output_config.format` schema or top-level `effort` invalidates the cache.

```java
.systemOfTextBlockParams(List.of(
    TextBlockParam.builder()
        .text(SYSTEM_PROMPT)                                   // byte-identical every request: no dates/ids interpolated
        .cacheControl(CacheControlEphemeral.builder().build())  // default 5m TTL
        .build()))
```

The beta equivalents are `systemOfBetaTextBlockParams` and `BetaTextBlockParam` / `BetaCacheControlEphemeral` [src].

Is caching worth it here? Our system prompt (instructions, MoSCoW rules, Given/When/Then examples, schema hints) will likely be 1–3K tokens, above the 512 minimum. Traffic is bursty: a reviewer runs the 2–3 samples back to back. That makes 5-minute caching pay off from the second call, and it is one extra builder call. The saving per run is cents, though. The main value is that it demonstrates the practice and shows up in the logged `cacheRead` numbers. Do not cache the per-request document or backlog.

**Recommendation:** Log `inputTokens`, `outputTokens`, `thinkingTokens`, `cacheCreation`, `cacheRead`, model and stop_reason for every call. Put one 5-minute `cache_control` breakpoint on a static system prompt, and keep the system prompt free of timestamps.

## 8. Streaming and `max_tokens`

- The skill says: "Non-streaming requests hit SDK HTTP timeouts at high `max_tokens` ... stream for anything above ~16K output" ([skill] model-migration checklist).
- The docs say: "Avoid setting a large `maxTokens` value without using streaming". Non-streaming requests time out after 10 minutes by default [docs].
- In 3.24.0 the "Streaming is required" guard (`RequestOptions.kt` [src]) only fires for a few old Opus 4 ids, or if you set a request timeout above 10 minutes. So the SDK won't stop us at 16K; the risk is a slow request timing out.
- Our expected output is 4–16K tokens of JSON, plus thinking at `medium`. Typical sample inputs (1–3 pages of notes, backlog of about 20 items) should produce about 3–8K output tokens (estimate, UNVERIFIED until measured).
- Non-streaming keeps the code and tests simple: one canned JSON body in WireMock, versus an SSE event fixture.
- If we later need more room, the SDK has a structured streaming path: `client.beta().messages().createStreaming(params)` + `BetaMessageAccumulator.create()`; `stream.peek(accumulator::accumulate)`; then `accumulator.message(BacklogResult.class)` (`BetaStructuredOutputsStreamingExample` [src]). GA equivalents: `client.messages().createStreaming` and `MessageAccumulator.message(Class)`.

**Recommendation:** Go non-streaming with `maxTokens(16000)` and effort `MEDIUM`. Cap output in the prompt (for example "at most 12 stories"), treat `MAX_TOKENS` as a clear error, and log `outputTokens` so we can see the headroom. Switch to `createStreaming` + accumulator with `maxTokens(32000)` only if real runs approach the cap.

## 9. Testing without the network

**Option A (recommended): WireMock + `baseUrl`.** The SDK's own tests use this pattern: `AnthropicOkHttpClient.builder().baseUrl(wmRuntimeInfo.httpBaseUrl).apiKey("sk-test-key")` (`BaseUrlE2ETest.kt`, `OkHttpClientTest.kt` [src]).

```java
@WireMockTest
class ClaudeBacklogAnalyzerTest {
    @Test
    void parsesStructuredReply(WireMockRuntimeInfo wm) throws Exception {
        stubFor(post(urlPathEqualTo("/v1/messages"))          // beta and GA both POST /v1/messages
            .willReturn(okJson(Files.readString(Path.of("src/test/resources/fixtures/structured-reply.json")))));
        AnthropicClient client = AnthropicOkHttpClient.builder()
            .baseUrl(wm.getHttpBaseUrl())
            .apiKey("sk-test-key")
            .maxRetries(0)                                     // so 5xx stubs fail fast
            .build();
        // ... call analyzer, assert typed result ...
        verify(postRequestedFor(urlPathEqualTo("/v1/messages"))
            .withHeader("Authorization", equalTo("Bearer sk-test-key"))   // SDK 3.x sends Bearer, not x-api-key
            .withRequestBody(matchingJsonPath("$.model", equalTo("claude-opus-5-5")))
            .withRequestBody(matchingJsonPath("$.output_config.format.type", equalTo("json_schema"))));
    }
}
```

Error-path tests: stub status 429/500/400 with a body like `{"type":"error","error":{"type":"rate_limit_error","message":"..."},"request_id":"req_test"}` ([skill] error-codes example shape). Then assert the typed exception or our mapped HTTP status. Add two more stubs: a 200 with `"stop_reason":"refusal"` and a 200 with `"stop_reason":"max_tokens"`. The `json_schema` value of `output_config.format.type` is the API's wire value and is **UNVERIFIED** here; assert on `$.output_config.format.schema` existing if it differs.

**Option B:** an SDK `Interceptor` short-circuits requests in-process (`addInterceptor(...)`, as in `BaseUrlE2ETest.shortCircuitingInterceptor` [src]). It needs no server, but the code is more verbose.

**Option C:** mock our own `BacklogAnalyzer` interface in controller and pipeline tests. This needs no SDK at all, and it is also what the offline mock mode reuses.

**Minimal valid Messages API response for a structured-output reply** (shape from the Messages API: `id`, `type`, `role`, `model`, `content`, `stop_reason`, `stop_sequence`, `usage`. The leading empty `thinking` block mirrors Opus 5.5's default `display: "omitted"`, so the test also proves we read blocks by type. The `text` value is the JSON document encoded as a string):

```json
{
  "id": "msg_01TestStructured",
  "type": "message",
  "role": "assistant",
  "model": "claude-opus-5-5",
  "content": [
    { "type": "thinking", "thinking": "", "signature": "test-signature" },
    {
      "type": "text",
      "text": "{\"keyRequirements\":[\"Users can reset passwords via email\"],\"stories\":[{\"title\":\"Password reset\",\"asA\":\"registered user\",\"iWant\":\"to reset my password by email\",\"soThat\":\"I can regain access\",\"description\":\"...\",\"acceptanceCriteria\":[{\"given\":\"a registered email\",\"when\":\"I request a reset\",\"then\":\"a reset link is sent\"}],\"priority\":\"MUST\",\"category\":\"FEATURE\",\"links\":[],\"sourceQuote\":\"users keep getting locked out\"}]}"
    }
  ],
  "stop_reason": "end_turn",
  "stop_sequence": null,
  "stop_details": null,
  "usage": {
    "input_tokens": 2048,
    "output_tokens": 512,
    "cache_creation_input_tokens": 0,
    "cache_read_input_tokens": 0
  }
}
```

Why this is enough: response validation is off by default (`responseValidation(boolean)` [src]), and absent optional fields come back as `Optional.empty()`. Only `id`, `content`, `model` and `usage.input_tokens` / `output_tokens` are read as required. Keep the JSON in `text` exactly in our POJO's field names. A typo makes `.text()` throw `AnthropicInvalidDataException`, which is itself worth one negative test. The same fixture files can back mock mode (D-07): load the `text` payload and deserialize it with our own `ObjectMapper`.

**Recommendation:** Use WireMock (`@WireMockTest`) with `baseUrl` + `apiKey("sk-test-key")` + `maxRetries(0)` and canned JSON fixtures for success, refusal, max_tokens, 429 and 500. Mock the project-owned interface everywhere above the Claude adapter.

## 10. Spring Boot gotchas

Checked against the latest Spring Boot BOM, `spring-boot-dependencies:4.2.1`, on Maven Central:

- **Jackson 2 vs 3.** Boot 4.x defaults to Jackson **3** (`jackson-bom 3.1.9`, package `tools.jackson`) and also manages Jackson **2** (`jackson-2-bom 2.21.9`). The SDK uses Jackson 2 (`com.fasterxml.jackson`) with its **own internal ObjectMapper**, so the two coexist without conflict. Boot will raise the SDK's Jackson 2 from 2.18.13 to 2.21.9. That satisfies the SDK's runtime check (minimum 2.13.4, same major, 2.18.1 blacklisted; `core/Check.kt` [src]). If the check ever fires wrongly, there is an escape hatch, `checkJacksonVersionCompatibility(false)`, but the docs warn against it.
- **Annotations.** Our POJOs use `com.fasterxml.jackson.annotation.*` (`@JsonPropertyDescription`, etc.), which the SDK reads. Jackson 3 still uses the `com.fasterxml.jackson.annotation` package, so the same annotations serve both. This is general Jackson 3 knowledge, **UNVERIFIED in this research**.
- Do not inject Spring's `ObjectMapper` into the SDK.
- **Kotlin stdlib.** Boot 4.2.1 manages `kotlin.version 2.4.21`, so the SDK's `kotlin-stdlib-jdk8 1.9.0` and `kotlin-reflect` are upgraded. That is fine: the SDK deliberately targets a 1.9 stdlib floor, and newer stdlibs are backward compatible. Expect about 2–3 MB of Kotlin jars in the fat jar. This is not a problem, but mention it if someone asks why Kotlin is on the classpath.
- **OkHttp.** Boot 4.2.1 does **not** manage OkHttp, so the SDK's `okhttp 4.12.0` is used as-is. With Boot 3.x, check `mvn dependency:tree`: older Boot BOMs managed OkHttp. **UNVERIFIED** which 3.x version they pinned.
- **OpenTelemetry API.** Boot raises the SDK's 1.62.0 to 1.68.0. That is harmless (API-only).
- **Docs disagree on the default Jackson version.** The SDK docs say "depends on version 2.19.4 by default", but the 3.24.0 POM declares 2.18.13. This is irrelevant under Boot, which overrides it either way.
- **One client.** Build one `AnthropicClient` bean with `destroyMethod = "close"` (§2), not one per request.
- **Blocking.** Calls block. On Spring MVC with virtual threads (`spring.threads.virtual.enabled=true`) that is fine. The async client `AnthropicOkHttpClientAsync` exists if we ever go reactive [src].
- **Logging hygiene.**
  - `AnthropicInvalidDataException` messages include the model's JSON.
  - `ANTHROPIC_LOG=debug` logs request and response bodies (UNVERIFIED exact content). Keep it off by default.
  - Never put the API key in `application.yml`; read it from the environment with `fromEnv()`.
- **API version.** SDK 3.x sends `anthropic-version: 2026-10-21`. Don't override it. Don't set `temperature` (400).

**Recommendation:** Let the Boot 4.x BOM manage Jackson 2 and Kotlin. Keep the SDK's ObjectMapper separate from Spring's. Run `mvn dependency:tree` once to confirm Jackson 2 is at 2.21.x and OkHttp at 4.12.0. Use one client bean and never log raw model output from exceptions.

---

## Summary of recommendations

1. `com.anthropic:anthropic-java:3.24.0` (Java 8+ baseline).
2. One `AnthropicOkHttpClient.builder().fromEnv().maxRetries(2).timeout(PT5M)` bean, live mode only, behind a project interface.
3. `claude-opus-5-5`, explicit effort `MEDIUM`; no thinking config, sampling parameters or prefill.
4. Class-based structured outputs (`StructuredOutputConfig.<T>builder().effort(..).format(T.class)`), not tool use. No citations; use a `sourceQuote` field.
5. PDFBox text extraction → `PlainTextSource` document; native `Base64PdfSource` only as a fallback for scanned PDFs.
6. Typed catch chain. SDK retries 429, 5xx and IO. Check `REFUSAL` / `MAX_TOKENS` before `.text()`. Beta `fallbacksDefault()` + `SERVER_SIDE_FALLBACK_2026_07_01`.
7. Log usage on every call; one 5-minute cache breakpoint on the static system prompt.
8. Non-streaming, `maxTokens(16000)`; move to streaming + accumulator only if needed.
9. WireMock + `baseUrl` + canned Messages JSON; mock mode reuses the fixtures.
10. Boot 4.x BOM is compatible (Jackson 2.21.x, Kotlin 2.4.x, OkHttp 4.12.0 unmanaged).

**UNVERIFIED items:**

- Live acceptance of the auto-added `structured-outputs-2025-12-15` header next to the fallback beta.
- The GA-path `putAdditionalBodyProperty("fallbacks", ...)` route.
- Schema generation for Java records and enums.
- The `output_config.format.type` wire value `json_schema`.
- Realistic output token counts.
- OkHttp pinning in Boot 3.x BOMs.
- `ANTHROPIC_LOG=debug` content.
- Jackson 3 annotation package sharing.

## Sources

Skill bundle (`/private/tmp/claude-501/bundled-skills/2.1.332/f05cc0b2965b141e7696ceaaae4b24bf/claude-api/`):
- `java/claude-api/README.md` (package map, client, thinking, effort, caching, PDF, stop details, error type)
- `java/claude-api/tool-use.md` (structured output, non-beta tools, tool runner)
- `java/claude-api/streaming.md`
- `shared/error-codes.md` (status table, Opus 5.5 400s, typed exceptions by language)
- `shared/model-migration.md` → "Migrating to Claude Opus 5.5" (breaking changes, effort, safeguards, checklist); "`refusal` stop reason" (fallbacks semantics); "Migrating to Claude Opus 5 → New API features" (`fallbacks: "default"`)
- `shared/tool-use-concepts.md` § Structured Outputs, § forced tool_choice
- `shared/prompt-caching.md` (placement, minimums, economics)
- `shared/api-version-migration.md` (API version 2026-10-21; Java 3.0.0; Bearer auth)
- `shared/models.md`, `shared/live-sources.md`

SDK source (`github.com/anthropics/anthropic-sdk-java`, commit `f75a3172`, version 3.24.0):
- `README.md`; `anthropic-java-example/.../FallbacksExample.java`, `StructuredOutputsOutputConfigExample.java`, `StructuredOutputsRawExample.java`, `BetaStructuredOutputsExample.java`, `BetaStructuredOutputsStreamingExample.java`
- `anthropic-java-core/src/main/kotlin/com/anthropic/`: `core/ClientOptions.kt`, `core/Timeout.kt`, `core/RequestOptions.kt`, `core/StructuredOutputs.kt`, `core/Check.kt`, `errors/*.kt`, `models/messages/{Message,Usage,StopReason,RefusalStopDetails,DocumentBlockParam,PlainTextSource,StructuredTextBlock,StructuredMessageCreateParams}.kt`, `models/beta/messages/{MessageCreateParams,StructuredMessageCreateParams,StructuredOutputConfig,BetaUsage,BetaFallbackBlock}.kt`, `internal/core/http/StaticAuthHeaders.kt`
- `anthropic-java-client-okhttp/.../AnthropicOkHttpClient.kt`, `OkHttpClient.kt`; tests `BaseUrlE2ETest.kt`

Web:
- https://repo1.maven.org/maven2/com/anthropic/anthropic-java/maven-metadata.xml (latest 3.24.0, updated 2026-12-16) and the 3.24.0 POMs of `anthropic-java`, `anthropic-java-core`, `anthropic-java-client-okhttp`
- https://platform.claude.com/docs/en/api/sdks/java.md (Java SDK docs: install, config, retries, timeouts, undocumented params, Jackson)
- https://platform.claude.com/docs/en/build-with-claude/structured-outputs.md (Java tab, limits, compatibility)
- https://platform.claude.com/docs/en/build-with-claude/pdf-support.md (limits, cost, Java base64 example)
- https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-dependencies/4.2.1/spring-boot-dependencies-4.2.1.pom (Jackson 2/3, Kotlin, OpenTelemetry versions; no OkHttp)
