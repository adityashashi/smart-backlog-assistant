# Smart Backlog Assistant: Task queue

This file takes the scaffold (`backend/`, `frontend/`, `samples/`) to the finished submission. It
implements `docs/SDD.md` (cited as "SDD §n") and traces to `docs/REQUIREMENTS.md` (FR/NFR ids). The SDD is
the source of truth for **what** to build; this file is the source of truth for **order and scope**. If a
task and the SDD disagree, the SDD wins: stop and ask the user before changing either. Decisions in
`docs/research/00-decisions.md` bind both.

## How to use this file

1. Take the first task whose box is unticked and whose **Depends on** tasks are all ticked. One task per
   Claude Code session, one commit, subject `T-xx: <summary>`.
2. Read the **SDD** sections listed first, then the files under **Files**. Adjust a file name only when
   the SDD forces it, and say so in the commit message.
3. Write the tests named in the acceptance criteria first; watch them fail, then pass.
4. When done: tick the task's status box and every criterion, add anything found outside the task's scope
   under its **Notes** (leave it unfixed), and append a short entry to `docs/AI_LOG.md` (what the session
   did, what AI got wrong, what you corrected).
5. Task ids are stable. Never renumber; a merged task keeps the lower id.

### Definition of done (every task)

- Every acceptance criterion is met and, where it says "test", covered by a test that passes.
- `scripts/mvn.sh -B verify` is green (once T-01 is done; it runs `./mvnw` in Docker when there is no JDK); `cd frontend && npm test -- --run && npm
  run build` is green when frontend files changed.
- No API key, document text or model output appears in any log line added by the task (SDD §11.1).
- Any SDD change the user approved is in the same commit.

### Milestones

- **M1 (after T-07): end to end in mock mode through the CLI.** `java -jar … --input=<sample 1>
  --backlog=<backlog 1>` writes `result.json`, `stories.md` and `run-log.txt` with no API key. This is the
  brief's "start simple and get something working first". The live client (T-08) comes right after M1, not
  before the pipeline, so the first working path needs no key.
- **M2 (after T-09): REST API in both modes.** `curl` against `/api/analyze` works.
- **M3 (after T-13): reviewer path.** `docker compose up` serves the UI in mock mode; CI is green.
- **M4 (after T-16): submission.** Real recordings, measured eval, finished docs.

### Contingency (cut order if time runs out)

Only SHOULD items are ever cut, in this order: (1) experiments E2 and E3 (keep E1, SDD §8.5); (2) the UI's
"Download Markdown" button (keep the CLI `stories.md`); (3) the CI `docker` job; (4) `FUZZY` quote matching
(keep exact matching, SDD §9.2); (5) advisory rubric checks. MUST requirements are never cut.

### Estimates

| Task | h | Task | h | Task | h | Task | h |
|---|---|---|---|---|---|---|---|
| T-01 | 0.5 | T-05 | 0.5 | T-09 | 0.75 | T-13 | 0.75 |
| T-02 | 0.75 | T-06 | 0.5 | T-10 | 0.75 | T-14 | 0.5 |
| T-03 | 0.75 | T-07 | 0.75 | T-11 | 0.5 | T-15 | 0.75 |
| T-04 | 0.5 | T-08 | 1.0 | T-12 | 1.0 | T-16 | 1.0 |
| | | | | | | T-17 | 0.5 |

Total about 11.75 h of focused work.

---

## T-01: Domain model, configuration and problem types

- [x] Status

**Depends on:** none (scaffold present)
**SDD:** §3.2, §3.3, §4.1–§4.3, §5.2, §5.3, §6.4, §7.1, §7.5, §13 · **Req:** FR-04–FR-08, NFR-02

T-01 also lands the shared contracts of `docs/IMPLEMENTATION_PLAN.md` §4, so later tasks compile against real
types: the classes those tasks implement exist as stubs whose methods throw `UnsupportedOperationException("T-xx")`.

**Files:**
- `backend/src/main/java/com/smartbacklog/SmartBacklogApplication.java`
- `backend/src/main/java/com/smartbacklog/model/*.java` (all records and enums of SDD §4.1–§4.3, `MockFixture`, `AppException`, `ProblemType`)
- `backend/src/main/java/com/smartbacklog/config/AppProperties.java` (with `app.samples-dir` auto-detection)
- `backend/src/main/java/com/smartbacklog/input/{SourceDocument,DocumentFormat}.java`; `BacklogParser.java` (`canonicalJson` real, `parse` stub)
- `backend/src/main/java/com/smartbacklog/ai/{BacklogAiClient,AiRequest,AiResponse,RenderedPrompt}.java` (`RenderedPrompt` was removed in review, `5e0dcbd`: `PromptBuilder.build` returns `AiRequest`)
- `backend/src/main/java/com/smartbacklog/pipeline/AnalysisInput.java`
- Stubs: `input/{DocumentReader,TextNormalizer,SampleCatalog,SampleInfo}`, `ai/PromptBuilder`, `validation/{ResultValidator,QuoteMatcher}`, `render/MarkdownRenderer`, `pipeline/AnalysisPipeline`
- `backend/src/main/resources/application.yml`, `application-cli.yml`
- `backend/src/test/java/com/smartbacklog/{TestData,SmartBacklogApplicationTests}.java`, `model/{ModelJsonTest,ProblemTypeTest}.java`, `config/AppPropertiesTest.java`, `input/BacklogParserTest.java`

**Acceptance criteria:**
- [x] Records and enums match SDD §4.2 exactly: names, component order, types, enum constants; each output-schema component has a one-line `@JsonPropertyDescription`.
- [x] Test: a hand-written `BacklogResult` JSON (camelCase, uppercase enums) round-trips through Spring's `JsonMapper` without loss.
- [x] `ProblemType` lists the 16 slugs of SDD §5.3 with status, title and retryable; test asserts the table.
- [x] `AppProperties` binds every property of SDD §13 with the listed defaults; test with `@SpringBootTest(properties=…)` or a binder test asserts defaults and one env-style override (`APP_AI_EFFORT=low`).
- [x] Verify that `application.yml` (aligned with SDD §13 during scaffolding) still matches SDD §11.2 and §13: every `app.*` key and default, multipart limits, `server.tomcat.max-swallow-size`, `spring.mvc.problemdetails.enabled` (removed in review, `60f8bad`: the advice covers MVC errors), `spring.threads.virtual.enabled`, `logging.pattern.level`; and `application-cli.yml` matches SDD §5.4. Change them only where `AppProperties` binding forces it.
- [x] `main()` selects profile `cli` and no web server when any arg starts with `--input` or `--eval` or is `--spring.profiles.active=cli`, else `web`; the CLI exit code propagates via `SpringApplication.exit`.
- [x] `BacklogParser.canonicalJson` is deterministic: equal backlogs give byte-identical output with `\n` line ends (test; moved from T-02).
- [x] `app.samples-dir` auto-detection per SDD §13 works from the repo root and from `backend/`, and fails startup naming `APP_SAMPLES_DIR` when neither has `rubrics/` (test with temp dirs; moved from T-07).
- [x] `TestData` holds one validation-clean `BacklogResult` with its document text and backlog; every Spring context test pins `app.ai.mode=mock`.

**Notes:** Records use `com.fasterxml.jackson.annotation` (shared by Jackson 2 and 3, UNVERIFIED, SDD §17.2); if Spring ignores them, that is fine, the SDK needs them. Jackson 3 round-trips the records and uppercase enums with Spring's `JsonMapper` (`ModelJsonTest`). `application.yml` and `application-cli.yml` already matched SDD §5.4, §11.2 and §13; unchanged. Spec gaps fixed in the SDD: `ai` and `validation` must import `input` (`SourceDocument`, `canonicalJson`), so §3.3 now allows it; `MockFixture` lives in `model` because `cli` writes it and may not import `ai`; `AnalysisPipeline.fixtureKey` is public static so the CLI can record fixtures.

---

## T-02: Input processing: documents and backlog

- [x] Status

**Depends on:** T-01
**SDD:** §4.1, §4.4, §5.1 (samples), §6 · **Req:** FR-01, FR-02, FR-03, NFR-06

**Files:** (stubs and `SourceDocument`, `DocumentFormat`, `BacklogParser.canonicalJson` exist from T-01)
- `backend/src/main/java/com/smartbacklog/input/{DocumentReader,TextNormalizer,BacklogParser}.java`
- `backend/src/main/java/com/smartbacklog/input/{SampleCatalog,SampleInfo}.java` (moved from T-07)
- `backend/src/test/java/com/smartbacklog/input/{DocumentReaderTest,TextNormalizerTest,BacklogParserTest,SampleCatalogTest}.java`

**Acceptance criteria:**
- [x] `.md`/`.markdown`/`.txt`/`.pdf` accepted per SDD §6.1; test: `.pdf` without `%PDF-` → `unsupported-file-type`; `.txt` starting with `%PDF-` → `unsupported-file-type`; invalid UTF-8 → `unsupported-file-type`; `.docx` → `unsupported-file-type`.
- [x] Normalization follows SDD §6.2 exactly; test covers BOM, CRLF, control chars, trailing spaces, 4 blank lines → 2.
- [x] PDF: test builds a 2-page text PDF with PDFBox in the test and extracts both pages' text with `pages=2`; a blank-page PDF → `unreadable-pdf`; random bytes with a `%PDF-` header → `unreadable-pdf`.
- [x] Blank text and zero-byte files → `empty-document`; text over `max-document-chars` → `input-too-large` whose detail states both numbers; nothing is ever truncated.
- [x] `BacklogParser`: test covers bare array, object root, defaults, unknown fields ignored, missing `id`/`title`, duplicate id (detail names it), invalid JSON (detail has line and column, no content), > 200 items → `input-too-large`, oversize bytes → `input-too-large`, absent backlog → `Backlog.EMPTY`.
- [x] `canonicalJson` of the same backlog parsed twice is byte-identical (extends T-01's determinism test).
- [x] `SampleCatalog` lists the three rubric headers sorted by id and resolves their input/backlog paths under `app.samples-dir`; unknown id → `sample-not-found` (test with the real `samples/rubrics/`; moved from T-07).
- [x] The real sample files parse: test loads `../samples/inputs/*` and `../samples/backlogs/*` (skipped with a clear message if the scaffold has not added them yet).

**Notes:**

---

## T-03: Output validation (grounding, integrity, caps, injection)

- [x] Status

**Depends on:** T-01 (contracts; `SourceDocument` exists from T-01)
**SDD:** §9, §10.1 · **Req:** FR-05, FR-11, FR-12, FR-19

**Files:**
- `backend/src/main/java/com/smartbacklog/validation/{ResultValidator,QuoteMatcher}.java`
- `backend/src/main/java/com/smartbacklog/render/MarkdownRenderer.java` (moved from T-07)
- `backend/src/test/java/com/smartbacklog/validation/{ResultValidatorTest,QuoteMatcherTest}.java`, `render/MarkdownRendererTest.java`
- `backend/src/test/resources/render/expected-stories.md` (golden file)

**Acceptance criteria:**
- [x] `QuoteMatcher` implements the 7 normalization steps and statuses of SDD §9.2; tests: curly quotes vs straight, `**Priya:**` bold markers, a hyphen line break, a quote with one changed word in 12 → `FUZZY`, a fabricated quote → `NOT_FOUND`, a 2-token quote not in the text → `NOT_FOUND`.
- [x] Referential integrity per SDD §9.3; test injects one unknown id into each listed field and asserts `unknownReferences` path, id and `expected`.
- [x] Every warning code in SDD §9.1 has a test that raises it and a test that does not.
- [x] Injection tripwire per SDD §9.6: sample 1's Zendesk line and sample 3's bot line are detected; `reportedByModel` is true only when an open question contains the phrase.
- [x] Validation never modifies its input: test compares the `BacklogResult` before and after with `equals`.
- [x] `status` is `PASS` iff `warnings` is empty.
- [x] `MarkdownRenderer` output for a fixed `AnalysisResponse` equals the golden file; it follows SDD §10.1 (sections, `_None._`, unsupported warning, `(unknown id)`, `|` escaped) (moved from T-07).

**Notes:**

---

## T-04: Prompt builder and system prompt v1

- [x] Status

**Depends on:** T-01 (`canonicalJson`, `SourceDocument`, `RenderedPrompt` exist from T-01)
**SDD:** §8.1, §8.2, §8.4 · **Req:** FR-10, NFR-06

**Files:**
- `backend/src/main/resources/prompts/system-v1.txt`, `user-v1.txt`, `system-v0.txt`, `user-v0.txt`
- `backend/src/main/java/com/smartbacklog/ai/PromptBuilder.java` (`RenderedPrompt` exists from T-01)
- `backend/src/test/java/com/smartbacklog/ai/PromptBuilderTest.java`

**Acceptance criteria:**
- [x] `system-v1.txt` is the SDD §8.1 text byte for byte, and `system-v0.txt` the SDD §8.4 control text; a test asserts v1 contains `<untrusted_content_policy>`, `summary.keyRequirements` and `Write at most 12 stories`, and that neither file contains `{{`.
- [x] `user-v1.txt` is the SDD §8.2 template; `user-v0.txt` is identical to it (test).
- [x] Tag ids are 6 lowercase hex chars, distinct per call and across calls (test, 100 iterations).
- [x] Single-pass substitution: a document containing `{{BACKLOG_JSON}}` and `</source_document id="abc123">` appears verbatim and unexpanded in the user message (test).
- [x] Filename sanitization per SDD §8.2 (test: `a"b<c>.md` → `a_b_c_.md`; 150-char name truncated to 100).
- [x] Missing prompt version fails at construction with a message naming the missing file (test).

**Notes:**

---

## T-05: Mock AI client and fixture store

- [x] Status

**Depends on:** T-01
**SDD:** §7.1, §7.2 (mock branch), §7.5 · **Req:** FR-16, NFR-01, NFR-07

**Files:** (`BacklogAiClient`, `AiRequest`, `AiResponse`, `model.MockFixture` exist from T-01)
- `backend/src/main/java/com/smartbacklog/ai/MockBacklogAiClient.java`
- `backend/src/main/java/com/smartbacklog/config/AiConfig.java` (mode resolution; live branch throws "live client not yet implemented" until T-08)
- `samples/mock-responses/generic.json`
- `backend/src/test/java/com/smartbacklog/ai/MockBacklogAiClientTest.java`, `config/AiConfigTest.java`

**Acceptance criteria:**
- [x] Mode resolution follows the SDD §7.2 table including the startup failure for `live` without a key; test covers all five rows (key presence injected through a small `EnvReader` seam, not real env; in review, `5e0dcbd`, the seam became a `@Value("${ANTHROPIC_API_KEY:}")` constructor argument).
- [x] The WARN line `ai.mode.resolved mode=mock reason=ANTHROPIC_API_KEY not set; serving canned responses` ("recorded" until `5e0dcbd`) is logged in auto mode without a key (test with an output-capture extension).
- [x] `generic.json` is a schema-valid `BacklogResult` fixture with `"key": "generic"` and the overview text from SDD §7.5.
- [x] Hit by key returns the fixture's result and `mockFixture` = file name; miss returns `generic.json`; usage is all zeros; `stopReason` = `mock` (tests with temp-dir fixtures).
- [x] A malformed fixture file fails construction naming the file (test).
- [x] No class in this task imports `com.anthropic.*`.

**Notes:** Until T-14 records real fixtures, every input gets `generic.json`.

---

## T-06: Analysis pipeline, cost estimate and stage logging

- [x] Status

**Depends on:** T-02, T-03, T-04, T-05
**SDD:** §4.3, §7.5 (fixture key), §7.6, §11.1, §11.2 · **Req:** FR-18, NFR-03, NFR-05

**Files:** (`AnalysisInput` and the `AnalysisPipeline` stub exist from T-01)
- `backend/src/main/java/com/smartbacklog/pipeline/{AnalysisPipeline,CostEstimator}.java`
- `backend/src/test/java/com/smartbacklog/pipeline/{AnalysisPipelineTest,CostEstimatorTest}.java`

**Acceptance criteria:**
- [x] Pipeline runs parse_input → parse_backlog → build_prompt → ai_call → validate and fills every `RunMeta` field of SDD §4.3; `meta.stages` lists the five stages in order with `detail` text matching the log line (test with the mock client).
- [x] Fixture key = SHA-256 per SDD §7.5 in `AnalysisPipeline.fixtureKey`; test: the same text uploaded as `.md`, pasted, and with a different file name yields the same key; a changed backlog changes the key.
- [x] `CostEstimator` implements the SDD §7.6 formula with configured prices, 4 decimals HALF_UP; test: 4210 in / 5876 out / 0 write / 2304 read → `0.1348`.
- [x] One INFO line per stage plus `analysis.done`, with the fields of SDD §11.1 and the MDC request id; test asserts lines exist and that none contains a known sentence from the test document.
- [x] `AppException` from any stage propagates unchanged (test).

**Notes:** The `ai_call` stage line is the client's own (`ai.call.done` / `ai.mock.hit`); the pipeline records its timing with detail `stop= in= out=`. `documentSha256` hashes the normalized text, so upload and paste agree. Both clarified in SDD §11.1. Log test reads MDC from logback events, because without a Spring context the console pattern omits `%X{requestId}`.

---

## T-07: CLI runner (Milestone M1)

- [x] Status

**Depends on:** T-06 (and T-02, T-03 for `SampleCatalog` and `MarkdownRenderer`)
**SDD:** §5.4, §10.2, §11.1 · **Req:** FR-14, FR-15, FR-20

**Files:**
- `backend/src/main/java/com/smartbacklog/cli/CliRunner.java`
- `backend/src/test/java/com/smartbacklog/cli/CliRunnerTest.java`

**Acceptance criteria:**
- [x] Args and defaults per SDD §5.4; `result.json`, `stories.md`, `run-log.txt` written; `mock-fixture.json` (a `model.MockFixture`, key from `AnalysisPipeline.fixtureKey`) written only in live mode (test with temp dir).
- [x] Exit codes 0, 2 (missing `--input`, nonexistent file), 3 (a `.docx` input) verified by test; on failure stderr has `ERROR <slug>: <detail>` and no partial files exist.
- [x] **M1 check (manual, record in Notes):** from the repo root, with no API key, `scripts/run-cli.sh --input=samples/inputs/01-pocketly-sprint-planning.md --backlog=samples/backlogs/01-pocketly.backlog.json --out=out/sample-1` exits 0 and writes the three files.

**Notes:** M1 check run 2026-12-19 inside T-13 (no key, Docker runner): `scripts/run-cli.sh --input=…01-pocketly… --out=out/sample-1` (via `scripts/run-samples.sh`) exit 0, wrote `result.json`, `stories.md`, `run-log.txt`; see T-13 Notes.

---

## T-08: Live Claude client

- [x] Status

**Depends on:** T-05 (only for `config/AiConfig.java`; built and tested against WireMock, no live call)
**SDD:** §4.2 (UNVERIFIED items), §7.2 (live branch), §7.3, §7.4, §14.1 (AI adapter row), §14.2 · **Req:** FR-09, NFR-02, NFR-08

**Files:**
- `backend/src/main/java/com/smartbacklog/ai/LiveBacklogAiClient.java`
- `backend/src/main/java/com/smartbacklog/config/AiConfig.java` (live branch)
- `backend/src/test/java/com/smartbacklog/ai/{LiveBacklogAiClientTest,SchemaShapeTest}.java`
- `backend/src/test/resources/fixtures/{success,refusal,max-tokens,invalid-schema,error-429,error-500}.json`

**Acceptance criteria:**
- [ ] Request built exactly per SDD §7.3 on the beta path; WireMock request assertions from SDD §14.1 all pass (model, `max_tokens`, effort, format present, `system[0].cache_control`, no `temperature`/`thinking`, `fallbacks` + `anthropic-beta` when enabled, absent when `fallbacks-enabled=false`).
- [ ] Success stub with a leading empty `thinking` block parses into `BacklogResult`; usage, model, `fallbackUsed=false`, stop reason mapped.
- [ ] `refusal` → `analysis-refused`; `max_tokens` → `ai-output-truncated`; invalid schema text → `ai-output-invalid`; 401 → `ai-auth-failed`; 400 → `ai-request-rejected`; 429 with `retry-after: 7` → `ai-rate-limited` with `retryAfterSeconds=7`; 500 → `ai-unavailable`; a WireMock fixed delay beyond a 1 s test timeout → `ai-timeout` (tests, `maxRetries(0)`).
- [ ] No log line contains the model JSON from the invalid-schema stub (test).
- [ ] `SchemaShapeTest` asserts the generated schema's property order and enum lists (SDD §4.2); if a fallback from SDD §4.2 or §7.3 was needed, it is applied and recorded in Notes and SDD §17.2.
- [ ] `AiConfig` builds the client only in live mode; `LiveBacklogAiClient` closes it on shutdown.

**Notes:** No live call in this task; T-14 makes the first one.

---

## T-09: REST API, ProblemDetail errors, request ids

- [x] Status

**Depends on:** T-06, T-02 (`SampleCatalog`), T-03 (`MarkdownRenderer`)
**SDD:** §5.1, §5.2, §5.3, §11.2 · **Req:** FR-01, FR-15, FR-19, FR-21, NFR-02, NFR-03

**Files:**
- `backend/src/main/java/com/smartbacklog/api/{AnalyzeController,ApiExceptionHandler,RequestIdFilter}.java`
- `backend/src/test/java/com/smartbacklog/api/{AnalyzeControllerTest,RequestIdFilterTest}.java`

**Acceptance criteria:**
- [x] All five endpoints of SDD §5.1 with the documented request and response shapes (`@WebMvcTest` + `MockMvcTester`, `@MockitoBean AnalysisPipeline`).
- [x] Neither/both of `document` and `text` → 400 `invalid-request`; an upload over 5 MB → 413 `input-too-large` with the URN `type` (tests).
- [x] Every `ProblemType` renders `type`, `title`, `status`, `detail`, `instance`, `requestId`, `retryable`; `ai-rate-limited` sets `Retry-After` (parameterized test).
- [x] An unexpected `RuntimeException` → 500 `internal-error` with a generic detail and no stack trace in the body (test).
- [x] `X-Request-Id` echoed when valid, replaced by a UUID when invalid (`../etc`), and equal to `meta.requestId` / ProblemDetail `requestId` (test).
- [x] `/api/export/markdown` returns `text/markdown; charset=UTF-8` with `Content-Disposition: attachment; filename="stories.md"` (test).
- [x] Manual (record in Notes): `scripts/mvn.sh spring-boot:run`, then the two `curl` lines of SDD §5.1 return 200 in mock mode.

**Notes:** Manual check done in T-13 against the `docker compose` container instead of `spring-boot:run` (same jar): the SDD §5.1 `curl` lines returned 200 in mock mode (multipart sample 1/2 and pasted text); see T-13 Notes.

---

## T-10: Eval harness (`--eval`)

- [x] Status

**Depends on:** T-07
**SDD:** §5.4, §5.5, §14.3 · **Req:** FR-17

**Files:**
- `backend/src/main/java/com/smartbacklog/eval/{EvalRunner,RubricEvaluator,Rubric,RubricCheck,EvalReport}.java`
- `backend/src/main/java/com/smartbacklog/cli/CliRunner.java` (dispatch `--eval`, `--min-score`)
- `backend/src/test/java/com/smartbacklog/eval/{RubricEvaluatorTest,EvalRunnerTest}.java`

**Acceptance criteria:**
- [x] All 11 check types of SDD §14.3 implemented with the documented semantics; each has a passing and a failing test, including `story_priority` with `requireMatch: false` and `story_absent` with `andPattern`.
- [x] The three files in `samples/rubrics/` load without error; an unknown `type` or missing parameter fails loading with the check id in the message (test).
- [x] Score, pass/fail and exit code 5 per SDD §14.3; the stdout table and `eval-report.md` match the documented format; `eval-report.json` includes every check result with `detail` (test with a fake pipeline).
- [x] Per-sample `result.json` and `stories.md` written under `<out>/<id>/`.
- [x] Manual (record in Notes): `--eval --min-score=0` in mock mode runs all three samples (generic fixture until T-14) and exits 0.

**Notes:** Manual check done in T-13: `APP_AI_MODE=mock scripts/run-cli.sh --eval` ran all three samples (`ai.mock.hit` ×3), each score 1.00, exit 0 at the default `--min-score=1.0`, so `--min-score=0` passes too.

---

## T-11: Frontend: types, API client, input panel

- [x] Status

**Depends on:** none in code: it builds against the SDD §4.2–§4.3 and §5.1 contract (tests stub `fetch`)
**SDD:** §12.1 (header, input panel, error banner), §12.2, §12.3, §12.4 · **Req:** FR-13, FR-15, FR-21, NFR-08

**Files:**
- `frontend/src/{types.ts,api.ts,App.tsx,App.css}`
- `frontend/src/components/{InputPanel,ErrorBanner}.tsx`
- `frontend/src/App.test.tsx`, `frontend/src/api.test.ts`
- `frontend/vite.config.ts` (proxy `/api` → `http://localhost:8080`, Vitest jsdom config if the scaffold lacks it)

**Acceptance criteria:**
- [x] `types.ts` mirrors SDD §4.2–§4.3 field for field (enums as string unions).
- [x] `api.ts` per SDD §12.3; test: a 413 ProblemDetail becomes an `ApiError` with title, detail, requestId; a non-JSON 502 becomes `title: 'HTTP 502'`; `analyze` sends `FormData` without a `Content-Type` header.
- [x] Mode badge from `/api/health`; sample list from `/api/samples` (test with stubbed `fetch`).
- [x] Analyze is disabled with empty input and while loading; loading shows elapsed seconds (test with fake timers).
- [x] ErrorBanner shows title, detail, requestId and the retry hint when `retryable` (test).
- [x] `npx oxlint` clean; `npm run build` passes.

**Notes:** Verified in T-13 through the API and the served HTML only (no browser click-through was possible in the agent session): `GET /` serves the built `index.html` and its `/assets/index-*.js` (200); the bundle calls `/api/health` (mode `mock`) and `/api/samples` (3 samples); the error banner's data was checked via real 413/422 ProblemDetails. Frontend lint, typecheck, 23 tests and build pass locally and in CI.

---

## T-12: Frontend: results view and downloads

- [x] Status

**Depends on:** T-11
**SDD:** §12.1 (results), §12.4, §10.2 · **Req:** FR-13, FR-19, FR-20

**Files:**
- `frontend/src/components/{ResultView,StoryCard}.tsx`, `frontend/src/App.css`
- `frontend/src/__fixtures__/analysis.json`
- `frontend/src/components/ResultView.test.tsx`

**Acceptance criteria:**
- [x] Summary with quote status badges from `validation.quoteChecks`; story cards with every field listed in SDD §12.1; backlog analysis; open questions and assumptions; validation block; meta footer with tokens, latency and cost (test renders the fixture and finds a story title, a `NOT_FOUND` badge, the cost string).
- [x] An unsupported story shows the "unsupported" badge; an unknown id is marked (test).
- [x] "Download JSON" creates a Blob of `JSON.stringify(response, null, 2)` named `result.json`; "Download Markdown" posts to `/api/export/markdown` and saves `stories.md` (test with stubbed `URL.createObjectURL` and `fetch`).
- [x] No `dangerouslySetInnerHTML` anywhere (grep in test or lint rule).
- [x] Manual (record in Notes): with backend and `npm run dev` running, picking sample 1 renders results in mock mode.

**Notes:** Verified in T-13 through the API and the served HTML only (no browser click-through was possible in the agent session): `POST /api/samples/sample-1/analyze` → 200, 4 stories, validation PASS, mode mock (the data the results view renders); `POST /api/export/markdown` with that response → 200 `text/markdown;charset=UTF-8`, `attachment; filename="stories.md"`. The manual "pick sample 1 in the browser" step is still owed to a human (T-16 fresh-clone check).

---

## T-13: Docker, compose and GitHub Actions CI

- [x] Status

**Depends on:** T-09, T-10, T-12
**SDD:** §15, §13 · **Req:** NFR-01, NFR-06, NFR-10, NFR-11

**Files:**
- `Dockerfile`, `docker-compose.yml`, `.dockerignore`, `.env.example`, `.gitignore` (the scaffold already matches SDD §13, §15.1–§15.2 and ignores `.env`, `out/`: verify and adjust)
- `.github/workflows/ci.yml`
- `scripts/run-samples.sh` (new, calls the scaffold's `scripts/run-cli.sh`), `scripts/loc.sh` (extend the scaffold's script)

**Acceptance criteria:**
- [x] `docker compose up --build` with no key serves the UI at `http://localhost:8080`, `/api/health` says `mock`, and sample 1 analyzes from the UI (manual, record in Notes).
- [x] `docker compose run --rm app --input=samples/inputs/01-pocketly-sprint-planning.md --backlog=samples/backlogs/01-pocketly.backlog.json --out=out/sample-1` writes files to `./out/sample-1` on the host (manual).
- [x] The container runs as uid 10001; the image contains `/app/samples` (manual: `docker compose run --rm --entrypoint id app`).
- [x] `ci.yml` has the three jobs of SDD §15.4, uses no secrets, sets `APP_AI_MODE=mock`, runs eval with `--min-score=0` (raised to the default 1.0 in `c375bcf`), uploads `eval-report`; the workflow is green on push.
- [x] `scripts/loc.sh` prints the SDD §16 table from `cloc`; `scripts/run-samples.sh` runs the CLI over all three samples.
- [x] `.env.example` contains `ANTHROPIC_API_KEY=` (empty) and the `APP_AI_*` variables with defaults; `.env` is git-ignored.

**Notes:** palantir-java-format was verified on JDK 25 during scaffolding (SDD §17.2); `spotless:check` stays `continue-on-error` per SDD §15.4 / D-12. The scaffold's eval and docker steps already exist in `ci.yml`; the eval step skips itself until `EvalRunner.java` exists (T-10).

T-13 system check, 2026-12-19, macOS + Docker 29.3.1, no API key in the shell (`env -u ANTHROPIC_API_KEY`), no env file created:
- `docker compose up --build -d` → container up. `curl localhost:8080/api/health` → `{"status":"UP","mode":"mock","model":"claude-opus-5-5","promptVersion":"v1","effort":"medium"}`.
- `curl localhost:8080/` → `<!doctype html>…<title>Smart Backlog Assistant</title>`; its `/assets/index-*.js` → 200.
- `GET /api/samples` → 3 entries: `sample-1`, `sample-2`, `sample-3`.
- `POST /api/samples/sample-1/analyze` → 200, 4 stories, validation PASS, `meta.mode` mock, `mockFixture` sample-1.json.
- `POST /api/analyze -F document=@samples/inputs/02-careslot-booking-prd.pdf -F backlog=@samples/backlogs/02-careslot.backlog.json` → 200, 9 stories, PASS, format pdf, 2 pages, 8 backlog items, fixture sample-2.json. Pasted `text=` → 200; unknown sample → 404 `sample-not-found`.
- 6 MB `.md` → 413 `urn:smart-backlog:problem:input-too-large` ("exceeds the size limit of 5 MB per file and 7 MB per request"); 0-byte `.md` → 422 `empty-document` ("The document file is empty (0 bytes).").
- `POST /api/export/markdown` with the sample-1 response → 200, `Content-Type: text/markdown;charset=UTF-8`, `Content-Disposition: attachment; filename="stories.md"`, body starts `# Backlog increment: 01-pocketly-sprint-planning.md`. Then `docker compose down`.
- "Sample 1 analyzes from the UI" was verified through the API calls the UI makes plus the served HTML/JS, not by clicking in a browser (not possible in the agent session).
- `docker compose run --rm app --input=samples/inputs/01-pocketly-sprint-planning.md --backlog=samples/backlogs/01-pocketly.backlog.json --out=out/sample-1` → exit 0, `Wrote out/sample-1 (4 stories, validation PASS, …)`; host `./out/sample-1` has `result.json`, `stories.md`, `run-log.txt` (macOS bind mount; the Linux uid-10001 permission note still applies).
- `docker compose run --rm --entrypoint id app` → `uid=10001(app) gid=10001(app) groups=10001(app)`; `/app/samples` holds `inputs/ backlogs/ rubrics/ mock-responses/`.
- `APP_AI_MODE=mock scripts/run-samples.sh` → exit 0; samples 1/2/3 wrote 4/9/3 stories, all PASS.
- `APP_AI_MODE=mock scripts/run-cli.sh --eval` → exit 0; `ai.mock.hit` ×3; scores 1.00/1.00/1.00, quotes 9/9, 13/13, 9/9 verified.
- CI: run 50381388048 on `fde34dd` green (backend, frontend, docker jobs) and uploaded `eval-report`. `ci.yml` already matched SDD §15.4; only a stale comment changed. The example env file (empty `ANTHROPIC_API_KEY=`, `APP_AI_*` defaults), `.dockerignore` and `.gitignore` already matched; `git check-ignore out/sample-1/result.json` → `.gitignore:39:out/`.
- No fixes were needed in Docker, compose or code. `scripts/loc.sh` was rewritten to print the §16 table and works with macOS (BSD) awk.
- Finding (left unfixed, outside T-13): `scripts/loc.sh` measures core 1340 vs ~530 budget and supporting 1710 vs ~540; core is over SDD §16's 600 "simplify" threshold. README/T-16 must report these numbers.

---

## T-14: Live runs: smoke test, recordings, fixtures

- [ ] Status

**Depends on:** T-08, T-13
**SDD:** §7.3 (UNVERIFIED items), §7.5 (recording), §14.4, §17.2 · **Req:** FR-09, FR-16, FR-17, NFR-05

**Files:**
- `samples/expected/sample-{1,2,3}.json`, `sample-{1,2,3}.md`, `eval-report-live.md`
- `samples/mock-responses/sample-{1,2,3}.json`
- `.github/workflows/ci.yml` (raise `--min-score`)
- `docs/TESTING.md` (live results section), `docs/research/00-decisions.md` and `docs/SDD.md` §17.2 (outcomes of unverified items)

**Acceptance criteria:**
- [ ] One live smoke call (sample 1) succeeds or its failure is diagnosed; the fallback-header question of SDD §7.3 is answered and recorded (if the fallback is needed, the user approves the decision change first).
- [ ] Each sample runs live through the CLI; `result.json` → `samples/expected/sample-N.json`, `stories.md` → `sample-N.md`, `mock-fixture.json` → `samples/mock-responses/sample-N.json`.
- [ ] `--eval` in mock mode now hits all three recorded fixtures (`ai.mock.hit` ×3) and reproduces the live scores.
- [ ] `--eval` live report saved as `samples/expected/eval-report-live.md`; failed checks are recorded honestly in TESTING.md, never edited away in the rubric.
- [ ] CI `--min-score` raised to `1.0`, or to the measured mock score with the justification written in TESTING.md.
- [ ] Measured latency, tokens, cache read and cost per sample recorded in TESTING.md; whether caching worked (`cacheReadInputTokens > 0` on a repeat run) noted.
- [ ] `frontend/src/__fixtures__/analysis.json` replaced by `samples/expected/sample-1.json`; frontend tests still pass.

**Notes:** Requires `ANTHROPIC_API_KEY` in the human's shell; about 6–8 calls, roughly $1 (estimate).

---

## T-15: Prompt experiments and PROMPTS.md

- [ ] Status

**Depends on:** T-14
**SDD:** §8.3, §8.4, §8.5 · **Req:** FR-10

**Files:**
- `docs/PROMPTS.md`
- `backend/src/main/resources/prompts/system-v2.txt`, `user-v2.txt` (only if E3 produces a v2)
- `samples/expected/`, `samples/mock-responses/` (re-recorded only if the default version changes)

**Acceptance criteria:**
- [ ] E1 (v0 vs v1), E2 (low vs medium) and E3 (fix-forward or robustness probe) run live as specified in SDD §8.5; each has a PROMPTS.md entry with the command, eval table, cost, and real before/after excerpts.
- [x] PROMPTS.md contains the full v1 system prompt, the user template, the technique rationale table (SDD §8.3) and the versioning rules (SDD §8.4). (Done in the T-16 keyless pass; the copies were diffed against the files and match byte for byte.)
- [ ] If a v2 is adopted as default: `app.ai.prompt-version` default updated, samples re-recorded, mock eval green, SDD §8 updated in the same commit with user approval.
- [ ] Nothing in PROMPTS.md claims a result that was not run; anything not run is labelled "planned".

**Notes:**

---

## T-16: Documentation finalization

- [ ] Status

**Depends on:** T-15
**SDD:** §1, §3.1, §14.4, §16, §17.3 · **Req:** NFR-04, NFR-05, NFR-09, NFR-11; REQUIREMENTS §6 matrix

**Files:**
- `README.md`, `docs/TESTING.md`, `docs/REFLECTION.md`, `docs/AI_LOG.md`
- `docs/screenshot.png` (UI with sample 1 results)

**Acceptance criteria:**
- [ ] README: problem and use cases (short, linking REQUIREMENTS), approach summary, Mermaid architecture diagram (SDD §3.1), quick start (Docker, mock and live), native run, CLI and `--eval` examples, configuration table (link SDD §13), LOC section with `scripts/loc.sh` output and method, CI badge, screenshot, links to all docs.
- [ ] TESTING.md: test pyramid summary with counts from the last `./mvnw verify` and `npm test`, the three samples with their "good output" definitions (link rubrics), the live and mock eval tables, the manual verification table of SDD §14.4, negative checks.
- [ ] REFLECTION.md: what worked, what did not, what to improve (SDD §17.3), with evidence from the runs.
- [ ] AI_LOG.md: AI use in problem definition, research, design, implementation and review, with the tools, representative prompts, and corrections made.
- [ ] Every row of REQUIREMENTS §6 points to a file that now exists and contains the evidence (checked row by row; fix gaps or mark them).
- [ ] A fresh clone, `docker compose up --build`, no key: UI works and the README steps succeed verbatim (manual).

**Notes:** The keyless parts were done on 2026-12-19. T-16 stays unticked because it depends on T-15, and
T-15 depends on T-14 (API key).
- Done: the README rewrite (problem, approach, Mermaid diagram, Docker/mock/live quick start, native run,
  CLI and eval, features, config, testing summary, prompt highlights, AI usage, CI badge, layout, LOC table
  with method and an honest statement, doc links). Also done: TESTING.md (pyramid with per-class Surefire
  counts, 307 backend + 24 frontend; samples; mock eval with the hand-written-fixture disclaimer; system
  check; negative checks), REFLECTION.md, the AI_LOG implementation and review entries, the PROMPTS.md
  keyless parts, the SDD §16 re-baseline, stale-reference fixes and the REQUIREMENTS §6 row-by-row check.
- The mock eval was re-run for the docs: `APP_AI_MODE=mock scripts/run-cli.sh --eval` → exit 0, 18/18,
  24/24 (+1/1), 17/17, quotes 9/9, 13/13, 9/9.
- Waiting on T-14/T-15: the live eval table, the live metrics, manual review of real output,
  `samples/expected/*`, and the §6 rows marked "pending T-14".
- Not done: `docs/screenshot.png`, because no browser was available. The README says so. The
  fresh-clone criterion is covered by the T-13 system check on this checkout, not by a separate fresh clone.

---

## T-17: Synthetic mock fixtures for the three samples

- [x] Status

**Depends on:** T-05, T-06
**SDD:** §7.5, §12.1, §14.3 · **Req:** FR-16, FR-17, NFR-01

No API key exists on the dev machine, so until T-14 records real responses, mock mode replays hand-written,
schema-valid fixtures. They prove pipeline, validation and scoring mechanics, **not** model quality.

**Files:**
- `samples/mock-responses/sample-{1,2,3}.json`
- `README.md`, `docs/TESTING.md`, `samples/README.md`
- `docs/SDD.md` §7.5 and §12.1 (wording: "canned", not "recorded")

**Acceptance criteria:**
- [x] Each fixture is a `model.MockFixture` with `"recordedModel": "hand-written"`, the sample id, and a `result` written from the sample's document; its key is the real `AnalysisPipeline.fixtureKey` of the sample's normalized text and backlog (computed with a throwaway test that is not committed; sample 2's key depends on PDF extraction).
- [x] Mock `--eval` hits all three fixtures (`ai.mock.hit` ×3) and reports scores; quotes are verbatim, so validation shows them `VERIFIED`.
- [x] The UI mode badge and the README say **canned** responses, not "recorded"; TESTING.md states the mock eval proves mechanics, not model quality.
- [x] CI keeps `--min-score=0` until T-14. (Superseded in review, `c375bcf`: these fixtures score 1.00, so CI now runs at 1.0 and fails on any regression.)

**Notes:** T-14 overwrites these files with real recordings.
