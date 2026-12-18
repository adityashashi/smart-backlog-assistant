# backend: Spring Boot 4.2 + Java 25 (Maven)

One app, two front doors: REST (`api`, web profile) and the CLI (`cli` profile, no web server). Both call
`pipeline.AnalysisPipeline`. Spec: SDD §3 components, §4 domain, §5 interfaces, §6 input, §7 AI, §9 validation,
§11 logging, §13 config, §14 tests. Path rules: `.claude/rules/backend-java.md`, `.claude/rules/ai-and-prompts.md`.

Build and test only through `scripts/mvn.sh` (repo root; runs `./mvnw` in Docker when there is no JDK 25).

## Packages (SDD §3.3)

Base package `com.smartbacklog`. Allowed dependencies, and nothing else:

- `api`, `cli` → `pipeline`, `input`, `render`, `model` (`cli` also → `eval`)
- `eval` → `pipeline`, `input`, `render`, `model`
- `pipeline` → `input`, `ai`, `validation`, `model`, `config`
- `ai`, `validation` → `model`, `config`, `input` (`SourceDocument`, `BacklogParser.canonicalJson`); `input`, `render` → `model`, `config`
- `model` → nothing but `com.fasterxml.jackson.annotation`
- `com.anthropic.*` is imported only in `ai.LiveBacklogAiClient` and `config.AiConfig`.

Class names and files come from SDD §3.2 and the task's **Files** list. A new class outside that list needs a reason.

## Java style

- DTOs, schema types, config and results are **records**; enums for closed sets (SDD §4.2 constants, uppercase).
  Records the model fills keep the SDD §4.2 component order (it is the schema order, which grounds quotes first)
  and carry a one-line `@JsonPropertyDescription`.
- Constructor injection, `final` fields, no field injection. `var` for obvious local types.
- Errors are `AppException(ProblemType, detail)`; `ProblemType` (SDD §5.3) is the one source of slug, status,
  title and retryable. The detail names the problem with numbers and ids, never document text.
- Format with `scripts/mvn.sh -B -q spotless:apply` (palantir-java-format); the stop hook runs it too.

## Spring Boot 4 specifics (they differ from Boot 3 answers you may recall)

- Starter is `spring-boot-starter-webmvc` (not `-web`); test starters are `spring-boot-starter-*-test` companions.
- Jackson 3 is Spring's mapper: inject `tools.jackson.databind.json.JsonMapper`, not `ObjectMapper`. Annotations
  stay in `com.fasterxml.jackson.annotation`. Properties moved to `spring.jackson.json.read/write.*`.
- The Anthropic SDK uses Jackson 2 (`com.fasterxml.jackson.databind`) with its own internal mapper. Keep the two
  mappers separate; never hand Spring's mapper to the SDK.
- `@MockitoBean` / `@MockitoSpyBean` (`org.springframework.test.context.bean.override.mockito`); `@MockBean` is gone.
- `@WebMvcTest` lives in `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest`; use `MockMvcTester`.
- Errors: one `@RestControllerAdvice extends ResponseEntityExceptionHandler` renders RFC 9457 `ProblemDetail`
  with `requestId` and `retryable` (SDD §5.3). `spring.mvc.problemdetails.enabled` is not set: the advice
  already covers Spring MVC's own errors, and Boot's handler would back off anyway.
- Config is a `@ConfigurationProperties("app")` record tree, `@Validated`; code reads `AppProperties`, never
  `System.getenv`. The one exception: `AiConfig` takes `@Value("${ANTHROPIC_API_KEY:}")` and keeps only whether it
  is present; the SDK reads the key itself through `fromEnv()`.

## Anthropic SDK

Identifiers (builders, enums, exception classes, beta constants) come from `docs/research/01-anthropic-java-sdk.md`
and SDD §7.3–§7.4, copied, never recalled. When a compile error shows an identifier is wrong, apply the fallback
the SDD lists for that UNVERIFIED item and record it in the task Notes and SDD §17.2. Inventing a replacement
method name is a guess; ask instead.

## Logging

SLF4J, logger per class, message format `event key=value …` exactly as the SDD §11.1 catalogue lists it.
MDC `requestId` is set by `RequestIdFilter` (web) or the CLI (`cli-<8 hex>`). Allowed values: ids, counts, sizes,
durations, token counts, slugs, sanitized file names, the first 8 hex of the document SHA-256.

## Tests (SDD §14)

- JUnit 6 + AssertJ, under `src/test/java/com/smartbacklog/<package>/`, named `<Class>Test`.
- Pure classes (`input`, `validation`, `render`, `PromptBuilder`, `CostEstimator`, `RubricEvaluator`) get plain
  unit tests with no Spring context.
- `LiveBacklogAiClient`: `@WireMockTest` (`wiremock-standalone`), client built with
  `.baseUrl(wm.getHttpBaseUrl()).apiKey("sk-test-key").maxRetries(0)`; canned bodies in
  `src/test/resources/fixtures/`. OkHttp 5 / `mockwebserver3` clash with the SDK's OkHttp 4.12: leave them out.
- Web slice: `@WebMvcTest` + `MockMvcTester` + `@MockitoBean AnalysisPipeline`.
- Every test runs offline with no key: pin `app.ai.mode=mock` for any Spring context test.
- Log assertions use Spring's `OutputCaptureExtension` and assert that a known sentence of the test document is absent.
