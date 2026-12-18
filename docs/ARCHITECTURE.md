# Architecture

> Status: implemented (T-01 … T-13, T-17), reviewed and green in CI. Live runs against the real API are
> pending T-14 (no API key yet), so the mock fixtures are hand-written and the live cost/latency figures
> below are estimates.

The Smart Backlog Assistant is one stateless Spring Boot application (D-02, D-09). A request enters
through either the React UI or the CLI (D-03, D-04), runs through one pipeline and comes back as
`result + validation + meta`. The model is called once per run (D-13). Everything around that call is
deterministic code that prepares the input and checks the output. The design rationale is in
[SDD](SDD.md) §1.4: the model does the semantic work and code does the verification.

## Component diagram

The red nodes are the only place AI runs at runtime. AI used during development is covered in
[AI_LOG.md](AI_LOG.md).

```mermaid
flowchart LR
  subgraph clients["Front doors"]
    UI["React SPA<br/>frontend/"]
    CLI["CliRunner<br/>--input / --eval"]
  end
  subgraph app["Spring Boot app: one JVM, one container"]
    API["AnalyzeController<br/>REST + ProblemDetail"]
    PIPE["AnalysisPipeline<br/>orchestrates, times stages"]
    IN["DocumentReader + BacklogParser<br/>detect, extract with PDFBox, normalize, limit"]
    PB["PromptBuilder<br/>system-v1.txt + user-v1.txt"]
    AIC{{"BacklogAiClient interface"}}
    LIVE["LiveBacklogAiClient<br/>Anthropic Java SDK"]:::ai
    MOCK["MockBacklogAiClient<br/>samples/mock-responses/"]
    VAL["ResultValidator<br/>quotes, ids, caps, injection"]
    REN["MarkdownRenderer"]
    EVAL["EvalRunner<br/>samples/rubrics/"]
  end
  CLAUDE[("Anthropic Messages API<br/>claude-opus-5-5<br/>structured output")]:::ai
  UI -->|"multipart: document or text + backlog"| API
  CLI -->|"files from disk"| PIPE
  CLI -->|"--eval"| EVAL
  EVAL --> PIPE
  API --> PIPE
  PIPE -->|"1 bytes"| IN
  IN -->|"2 SourceDocument + Backlog"| PB
  PB -->|"3 system + user message"| AIC
  AIC --> LIVE
  LIVE -->|"4 one Messages call"| CLAUDE
  AIC --> MOCK
  AIC -->|"5 BacklogResult + usage"| VAL
  VAL -->|"6 ValidationReport"| PIPE
  PIPE -->|"7 AnalysisResponse"| API
  PIPE --> REN
  classDef ai fill:#ffd6d6,stroke:#c00,stroke-width:2px
```

## Components

Responsibilities in brief. The full table is in SDD §3.2, and each section cited below has the detail.

| Component | Package | Responsibility | SDD |
|---|---|---|---|
| `SmartBacklogApplication` | root | Chooses CLI (no web server) or web mode from the args; propagates the CLI exit code | §3.2 |
| `AnalyzeController`, `ApiExceptionHandler`, `RequestIdFilter` | `api` | Five endpoints, RFC 9457 errors, `X-Request-Id` | §5.1–§5.3, §11.2 |
| `CliRunner` | `cli` | `--input` / `--eval` runs, output files, exit codes | §5.4 |
| `AnalysisPipeline`, `CostEstimator` | `pipeline` | Runs the stages in order, times them, logs one line each, builds `RunMeta` | §4.3, §7.6, §11.1 |
| `DocumentReader`, `TextNormalizer`, `BacklogParser`, `SampleCatalog` | `input` | Type detection, PDF extraction, normalization, limits, backlog parsing, sample list | §6 |
| `BacklogAiClient`, `PromptBuilder` | `ai` | The model seam; versioned prompt files; single-pass templating | §7.1, §8 |
| `LiveBacklogAiClient` | `ai` | The only runtime AI call: one structured-output Messages request, stop-reason and exception mapping | §7.3, §7.4 |
| `MockBacklogAiClient` | `ai` | Replays canned fixtures by SHA-256 key, otherwise returns a generic fixture | §7.5 |
| `ResultValidator`, `QuoteMatcher` | `validation` | Quote grounding, id integrity, caps, injection tripwire. Pure functions that annotate and never mutate | §9 |
| `MarkdownRenderer` | `render` | `AnalysisResponse` → `stories.md` | §10.1 |
| `EvalRunner`, `RubricEvaluator` | `eval` | Scores each sample against its rubric JSON | §14.3 |
| `AppProperties`, `AiConfig` | `config` | `app.*` properties; resolves the mode and builds the single AI client bean | §7.2, §13 |
| Records, enums, `AppException`, `ProblemType` | `model` | Dependency-free types shared by every package | §4, §5.3 |

## Package dependency rules

Arrows point from a package to the packages it may import (SDD §3.3). `config` is left out of the diagram
for readability; `pipeline`, `ai`, `input`, `validation` and `render` may all read it.

```mermaid
flowchart TD
  api --> pipeline
  cli --> pipeline
  cli --> eval
  eval --> pipeline
  pipeline --> input
  pipeline --> ai
  pipeline --> validation
  api --> render
  cli --> render
  eval --> render
  ai --> model
  input --> model
  validation --> model
  render --> model
  pipeline --> model
```

- `api` and `cli` also use `input` and `model` directly; `eval` uses `input` and `model`.
- `model` depends on nothing except `com.fasterxml.jackson.annotation`.
- Only `ai.LiveBacklogAiClient` and `config.AiConfig` import `com.anthropic.*`, so the SDK is confined
  to one adapter and one factory.
- `validation` is pure and needs no Spring in its tests.

## Key design decisions

The binding list is [`research/00-decisions.md`](research/00-decisions.md).

| Id | Decision | Rationale |
|---|---|---|
| D-01 | Build the brief's sample project | Reviewers already know what good output looks like for it |
| D-02, D-03 | Spring Boot backend, React + TypeScript + Vite UI | Developer's choice; React replaces the Python-only Streamlit option |
| D-04, D-19 | UI and CLI share one pipeline | The CLI makes the samples and the eval scriptable |
| D-05, D-06 | Claude via the official Java SDK, `claude-opus-5-5` by default and configurable | One AI provider; reviewers can pick a cheaper model |
| D-07, D-20 | Mock mode when no key is set | Reviewers can run everything without a key |
| D-08, D-18, D-21 | One container serves the API and the built SPA | One-command run, no CORS, no local JDK needed |
| D-09 | No persistence | A well-executed simple solution beats an incomplete complex one |
| D-13 | One call, structured outputs, not tool use; effort `medium`; no prefill or temperature | Opus 5.5 rejects forced `tool_choice`; one prompt to iterate on, half the latency and cost of two steps |
| D-14 | Extract PDF text locally with PDFBox | The quote check needs the exact text the model saw; keeps mock mode deterministic |
| D-15 | Every schema field required; requirements before stories; no `reasoning` field | Structured-output limits; quote-first grounding; avoids reasoning-extraction refusals |
| D-16 | Bonuses B1–B7 in scope | Each one shows evidence for a specific evaluation criterion |
| D-17 | Editing, streaming, LLM-as-judge, integrations, auth are out of scope | Scope guidance; listed as future work |
| D-10 | About 500 core LOC, measured and reported | The brief's 200–500 guidance; Java + React boilerplate is reported separately |

Decisions settled during spec review (see [AI_LOG.md](AI_LOG.md)): validation annotates and never mutates
the result; there is no automatic retry on `max_tokens`; the live client comes after the mock CLI
milestone so that the first working path needs no key.

## Deployment view

Verified in T-13 with no key: `samples/` is baked into `/app/samples`, compose mounts `./out` at `/app/out`,
the container runs as uid 10001, and the UI, API and CLI all work inside it ([TESTING](TESTING.md#end-to-end-system-check)).

```mermaid
flowchart LR
  B["Browser"] -->|"HTTP :8080"| C
  T["Terminal: docker compose run app --input=..."] --> C
  subgraph C["Container smart-backlog-assistant, uid 10001"]
    J["java -jar app.jar<br/>Spring Boot: static SPA + /api, or CLI by args"]
    S[("/app/samples<br/>inputs, backlogs, rubrics, fixtures")]
    O[("/app/out<br/>bind mount to ./out")]
  end
  J -->|"HTTPS, live mode only"| A[("api.anthropic.com")]:::ai
  classDef ai fill:#ffd6d6,stroke:#c00,stroke-width:2px
```

- Multi-stage build (SDD §15.1): `node:24-alpine` builds the SPA, `maven:3.10.3-eclipse-temurin-25`
  packages the jar with the SPA under `classpath:/static`, and `eclipse-temurin:25-jre` runs it as a
  non-root user.
- The same image serves the web app and the CLI because the arguments pass through `ENTRYPOINT`.
- No compose healthcheck: the JRE image ships without `curl` or `wget`. Check `/api/health` by hand.
- The key is read from the environment (`.env` through compose). It is never logged, returned or
  written to a file.

## Mock vs live mode

Resolved once at startup by `AiConfig` (D-20, SDD §7.2):

| `APP_AI_MODE` | `ANTHROPIC_API_KEY` | Mode | Log |
|---|---|---|---|
| `auto` (default) | set | live | INFO `ai.mode.resolved mode=live … reason=api-key-present` |
| `auto` | unset | mock | WARN `ai.mode.resolved mode=mock reason=ANTHROPIC_API_KEY not set; serving canned responses` |
| `live` | unset | startup fails | `APP_AI_MODE=live requires ANTHROPIC_API_KEY` |
| `live` | set | live | INFO |
| `mock` | any | mock | INFO `reason=configured` |

| | Live | Mock |
|---|---|---|
| Client | `LiveBacklogAiClient` (SDK built only here) | `MockBacklogAiClient` (no SDK client built) |
| Output | Fresh model output | Canned output for a known sample (hand-written until T-14), otherwise `generic.json` |
| Match | — | SHA-256 of the normalized document text + canonical backlog JSON, so upload, paste, UI sample and CLI all hit the same fixture |
| `meta` | Real tokens, cost, `stopReason`, served model, `fallbackUsed`, `fixtureKey` | Zero tokens, cost 0, `stopReason: "mock"`, `mockFixture` file name, `fixtureKey` |
| Validation and eval | Same code | Same code. The generic fixture's quotes deliberately fail grounding, which shows the check working |
| Cost and latency | About $0.15 and 20–60 s per run (estimates, to be measured in T-14) | Free, under 1 s |

Recording: in live mode the CLI also writes `mock-fixture.json`, keyed by `meta.fixtureKey`. T-14 will copy
these files into `samples/mock-responses/`, replacing the hand-written T-17 fixtures, so that mock mode
becomes a replay of real runs.
