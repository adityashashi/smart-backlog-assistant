# Smart Backlog Assistant

[![CI](https://github.com/adityashashi/smart-backlog-assistant/actions/workflows/ci.yml/badge.svg)](https://github.com/adityashashi/smart-backlog-assistant/actions/workflows/ci.yml)

The Smart Backlog Assistant turns one source document plus an optional existing backlog into a backlog
increment a team can review. The source can be meeting notes, a PRD or a chat export, as `.md`, `.txt` or
`.pdf`, and the backlog is JSON. The increment has a requirement summary in which every requirement carries
a verbatim quote from the source, INVEST user stories with Given/When/Then acceptance criteria, a MoSCoW
priority with a one-sentence rationale, a category and a size. It also compares the new work with the
existing backlog (duplicates, conflicts, gaps, suggested updates) and lists open questions instead of
guessing. A React UI and a CLI run the same pipeline inside one Spring Boot app, and everything runs
without an API key in mock mode.

**Approach.** The model does the semantic work in **one** structured-output call to Claude (Anthropic Java
SDK). The output schema puts the quoted requirements *before* the stories, so the model commits to its
evidence first. Deterministic code then checks that evidence: each quote must occur in the source, each id
must exist, and caps must hold. Findings are reported next to the result, and the model's output is never
silently changed. Inputs are treated as untrusted data: they are fenced in id-tagged XML and covered by an
injection policy and a tripwire. Quality is measured by a rubric-scored eval over three realistic samples.

> **Status.** The implementation is complete and CI is green: 307 backend tests and 24 frontend tests, a
> mock eval at 1.00 on all three samples, and a Docker image. **Not yet done:** live runs against the real
> API (T-14) and the prompt experiments (T-15). Both need an API key, which was not available during
> development. Every result below comes from **mock mode with hand-written fixtures**. These prove the
> pipeline, validation and scoring mechanics, not model quality ([TESTING](docs/TESTING.md#mock-eval)).

## Problem and use cases

Teams record requirements in formats nobody can plan from: planning transcripts full of side talk, PRDs
exported to PDF, and chat threads where the decision comes in message 40. Turning these into tickets by
hand is slow. Requirements get dropped, existing tickets get duplicated, contradictions slip through and
acceptance criteria end up untestable. Full statement: [REQUIREMENTS §1](docs/REQUIREMENTS.md#1-problem-statement).

| Use case | Input | What good output does |
|---|---|---|
| **UC-A** Sprint-planning transcript → stories | `.md` transcript + backlog | Ignores small talk and an injected instruction, matches a known bug to its ticket, raises a timeout disagreement as a conflict |
| **UC-B** PRD PDF → backlog with overlap detection | `.pdf` PRD + backlog | Flags the PRD's internal cancellation-window contradiction, maps SMS reminders to the existing ticket, lists telehealth as out of scope |
| **UC-C** Chat-thread triage → gaps and conflicts | `.txt` Slack export + backlog | Raises priority on a re-requested ticket, flags the security vs data-team conflict, asks what "make CI faster" means |

Details: [REQUIREMENTS §2](docs/REQUIREMENTS.md#2-use-cases).

## Architecture

AI runs at exactly one point at runtime: `LiveBacklogAiClient` calls the Anthropic Messages API (red nodes).
Everything else is deterministic Java or TypeScript.

```mermaid
flowchart LR
  subgraph clients["Front doors"]
    UI["React SPA"]
    CLI["CliRunner<br/>--input / --eval"]
  end
  subgraph app["Spring Boot app: one JVM, one container"]
    API["AnalyzeController<br/>REST + ProblemDetail"]
    PIPE["AnalysisPipeline<br/>orchestrates, times stages"]
    IN["DocumentReader + BacklogParser<br/>detect, extract with PDFBox, normalize, limit"]
    PB["PromptBuilder<br/>system-v1.txt + user-v1.txt"]
    AIC{{"BacklogAiClient interface"}}
    LIVE["LiveBacklogAiClient<br/>Anthropic Java SDK"]:::ai
    MOCK["MockBacklogAiClient<br/>canned fixtures"]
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

**Data flow:**

1. The UI or CLI hands the pipeline raw bytes.
2. The input stage detects the type, extracts PDF text with PDFBox, normalizes it, enforces size limits and
   parses the backlog.
3. The prompt builder wraps the document and the backlog in XML tags carrying random ids.
4. Claude returns JSON bound to the `BacklogResult` record. In mock mode, a canned fixture stands in.
5. and 6. The validator checks quotes, ids and caps, and reports its findings without changing the result.
7. The response combines `result`, `validation` and `meta` (tokens, cost, stage timings).

Full detail: [ARCHITECTURE](docs/ARCHITECTURE.md), [DATAFLOW](docs/DATAFLOW.md), [SDD §3](docs/SDD.md#3-architecture-and-components).

## Quick start (Docker, no API key needed)

```bash
docker compose up --build
# open http://localhost:8080
```

You need only Docker: no JDK, no Node. Without `ANTHROPIC_API_KEY` the app starts in **mock mode**:

- It logs a WARN line (`ai.mode.resolved mode=mock … serving canned responses`).
- `/api/health` reports `"mode":"mock"`, the UI shows a mock-mode badge, and every response carries
  `meta.mode: "mock"`.
- It serves canned responses for the three samples, matched by a SHA-256 of the normalized document text
  plus the canonical backlog. Any other input gets a generic placeholder result, whose quotes deliberately
  fail grounding, so you can see the check work.

In the UI, pick a sample (or upload or paste your own document and backlog) and click Analyze. Then download
`result.json` or `stories.md`.

**Live mode:**

```bash
cp .env.example .env          # then set ANTHROPIC_API_KEY=sk-ant-...
docker compose up --build
```

The default model is `claude-opus-5-5`; change it with `APP_AI_MODEL`. Each run reports its token use, its
latency and an estimated cost. The live path is covered by WireMock tests but has **not yet been run
against the real API** (T-14).

## CLI and eval

The CLI runs the same pipeline as the UI. `scripts/run-cli.sh` uses a local JDK 25 when one is on the PATH
and falls back to `docker compose run --build` otherwise. Run it from the repo root:

```bash
scripts/run-cli.sh --input=samples/inputs/01-pocketly-sprint-planning.md \
                   --backlog=samples/backlogs/01-pocketly.backlog.json --out=out/sample-1
# writes out/sample-1/result.json, stories.md, run-log.txt (and mock-fixture.json in live mode)

scripts/run-cli.sh --eval --out=out/eval   # all 3 samples, scored against samples/rubrics/
scripts/run-samples.sh                     # the CLI over all 3 samples
```

Mock eval output (this exact table is produced by the command above with no key):

```text
| Sample   | Mode | Required | Advisory | Score | Quotes verified | Validation | Result |
|----------|------|----------|----------|-------|-----------------|------------|--------|
| sample-1 | mock | 18/18    | 0/0      | 1.00  | 9/9             | PASS       | PASS   |
| sample-2 | mock | 24/24    | 1/1      | 1.00  | 13/13           | PASS       | PASS   |
| sample-3 | mock | 17/17    | 0/0      | 1.00  | 9/9             | PASS       | PASS   |
```

| Arg | Meaning |
|---|---|
| `--input=<file>` | Source document (`.md`, `.markdown`, `.txt`, `.pdf`); required unless `--eval` |
| `--backlog=<file>` | Backlog JSON (optional) |
| `--out=<dir>` | Output directory (default `out/<input name>`, or `out/eval`) |
| `--eval [--min-score=<0..1>]` | Score every sample; exit 5 if any falls below the threshold (default 1.0) |

**Exit codes:**

| Code | Meaning |
|---|---|
| 0 | Success |
| 1 | Internal error, including a failure to write the output |
| 2 | Usage error, such as a missing or unknown option or a nonexistent path |
| 3 | Input rejected |
| 4 | AI failure |
| 5 | Eval below the threshold |

On failure the CLI prints `ERROR <slug>: <detail>`. A failed analysis writes no output files.

**Running the CLI through compose directly:**

```bash
docker compose run --rm app --input=samples/inputs/01-pocketly-sprint-planning.md \
  --backlog=samples/backlogs/01-pocketly.backlog.json --out=out/sample-1
```

The samples are baked into the image, and `./out` is mounted at `/app/out`. On Linux, run
`mkdir -p out && chmod 777 out` first, because the container user is uid 10001. `scripts/run-cli.sh` doesn't
need this, because it runs the container as your own user.

**Native run (JDK 25 + Node 24):** `cd backend && ./mvnw spring-boot:run` serves the API on :8080. Then
`cd frontend && npm ci && npm run dev` serves the UI on http://localhost:5173 and proxies `/api` to :8080.
Tests: `scripts/mvn.sh -B verify` (it falls back to Maven in Docker when no JDK is installed), and in
`frontend/`, `npm run lint && npm run typecheck && npm test -- --run && npm run build`.

## Features

| Feature | Tier | Requirement |
|---|---|---|
| Upload or paste `.md`/`.txt`/`.pdf`; local PDF text extraction; 413/415/422 on bad input | Core | FR-01, FR-02 |
| Optional backlog JSON with clear 400s naming the problem | Core | FR-03 |
| User stories, Given/When/Then criteria, MoSCoW priority + rationale, category, estimate | Core | FR-04 … FR-06 |
| Requirement summary with verbatim quotes; backlog analysis; open questions and assumptions | Core | FR-07, FR-08 |
| One Claude call via the official Java SDK with structured outputs | Core | FR-09 |
| Versioned prompts, id-tagged inputs, untrusted-content policy | Core | FR-10 |
| React UI and CLI over the same pipeline; three built-in samples | Core | FR-13 … FR-15 |
| RFC 9457 ProblemDetail errors, CLI exit codes, one log line per stage | Core | NFR-02, NFR-03 |
| Offline mock mode with canned fixtures | Bonus | FR-16 |
| B1 quote-grounding check (`VERIFIED` / `FUZZY` / `NOT_FOUND`) | Bonus | FR-11 |
| B2 id integrity, caps, injection tripwire | Bonus | FR-12 |
| B3 deterministic rubric eval `--eval` | Bonus | FR-17 |
| B4 tokens, latency and estimated cost per run | Bonus | FR-18 |
| B5 Markdown export (HTML and unsafe links escaped) | Bonus | FR-19 |
| B6 prompt versioning (`promptVersion` in every result) | Bonus | FR-10 |
| B7 GitHub Actions CI; the mock eval fails the build below 1.0 | Bonus | NFR-10 |
| One-command Docker run, non-root container | Bonus | NFR-01, NFR-11 |

The UI has no screenshot here, because no browser was available in the development environment. The UI was
checked through the API calls it makes and through the HTML and JS it serves ([TESTING](docs/TESTING.md#end-to-end-system-check)).

## Configuration

Every setting is an environment variable (Spring relaxed binding; `.env.example` lists them all). The API
key comes only from the environment and is never logged or returned. Full table: [SDD §13](docs/SDD.md#13-configuration).

| Env var | Default | Purpose |
|---|---|---|
| `ANTHROPIC_API_KEY` | unset | Set it for live mode; leave it unset for mock mode |
| `ANTHROPIC_BASE_URL` | `https://api.anthropic.com` | SDK endpoint |
| `APP_AI_MODE` | `auto` | `auto` (live if a key is present), `live`, `mock` |
| `APP_AI_MODEL` | `claude-opus-5-5` | Model id |
| `APP_AI_EFFORT` | `medium` | `low`, `medium`, `high`, `xhigh`, `max` |
| `APP_AI_MAX_TOKENS` | `16000` | Output cap; hitting it returns 502 `ai-output-truncated` |
| `APP_AI_TIMEOUT` / `APP_AI_MAX_RETRIES` | `PT5M` / `2` | SDK request timeout and retries |
| `APP_AI_FALLBACKS_ENABLED` | `true` | Server-side model fallbacks (beta) |
| `APP_AI_PROMPT_VERSION` | `v1` | Selects `prompts/system-<v>.txt` and `user-<v>.txt` |
| `APP_AI_PRICE_{INPUT,OUTPUT,CACHE_WRITE,CACHE_READ}_PER_MTOK` | `4.00`, `20.00`, `5.00`, `0.20` | USD per million tokens, for the cost estimate |
| `APP_LIMITS_MAX_FILE_BYTES` / `_MAX_BACKLOG_BYTES` | `5MB` / `1MB` | Upload limits (413); they also set the multipart limits |
| `APP_LIMITS_MAX_DOCUMENT_CHARS` / `_MAX_BACKLOG_ITEMS` | `150000` / `200` | Content limits (413, never truncated) |
| `APP_SAMPLES_DIR` | auto-detects `./samples` or `../samples`; `/app/samples` in Docker | Samples, rubrics, fixtures |
| `LOGGING_STRUCTURED_FORMAT_CONSOLE` | unset | Set `ecs` for JSON logs |
| `SERVER_PORT` | `8080` | HTTP port |

## How it was tested

- **307 backend tests** (JUnit 6, AssertJ, WireMock, `@WebMvcTest`) and **24 frontend tests** (Vitest,
  Testing Library). All run offline with no key. They cover input edge cases (encrypted, scanned and
  oversized PDFs; bad UTF-8; malformed backlogs), every validation warning code, prompt fencing against
  fake closing tags, every SDK failure mapping (refusal, truncation, 401, 429 with Retry-After, 5xx and
  timeout), every ProblemDetail slug and every CLI exit code.
- **Rubric eval:** 60 deterministic checks over the three samples (59 required, 1 advisory). Mock mode
  scores 1.00 on every sample, with every quote verified. The fixtures are **hand-written**, so this proves
  the mechanics, not model quality.
- **End-to-end system check** in Docker with no key: health, served UI, the samples, a PDF upload, 413 and
  422 errors, Markdown export, CLI writes to the host, and uid 10001.
- **CI** on every push runs the backend build and tests, a formatting check, the mock eval (the build
  fails below 1.0), the frontend lint, typecheck, tests and build, and a Docker build.
- **Live results:** pending T-14 (needs an API key; about $1).

Details, the samples' "good output" definitions and the negative checks: [TESTING.md](docs/TESTING.md).

## Prompt engineering highlights

- **Quote-first grounding in one call.** The schema puts `summary.keyRequirements`, each with a verbatim
  quote, before `stories`, so the model extracts its evidence before it writes stories. The SDK's schema
  generator sorts properties alphabetically, so the client reorders the schema to record order, and
  `SchemaShapeTest` pins that order. Code then verifies every quote.
- **Permission not to know.** Gaps go to `openQuestions` and `assumptions`, not into invented criteria.
- **Injection hardening.** Inputs sit in XML tags with random per-request ids, and the system prompt carries
  an untrusted-content policy. A regex tripwire checks that the model reported each injection. All three
  samples contain a real injection attempt.
- **Backlog rules.** No story for a requirement the backlog already covers. Conflicts are raised, never
  settled by the model.
- **Versioned and measurable.** Prompt files are immutable and pinned by hash in a test. A `v0` control
  prompt exists for ablation. The iteration log records only real eval results (E1–E3 are still planned).

Full prompts, the rationale for each technique with citations, and the iteration log: [PROMPTS.md](docs/PROMPTS.md).

## How AI was used in development

Claude Code (Claude Opus 5.5) was used throughout, and the human made the product and process decisions.

- **Spec phase.** Claude Code transcribed the brief and asked clarifying questions. It ran three parallel
  research subagents, then drafted the decisions, the requirements, the SDD and the task plan.
- **Plan challenge.** An independent plan-review agent challenged the implementation plan and found 3
  blockers and 6 major issues before any code was written.
- **Implementation.** First a contract-first stage landed every shared type and stub. Then up to 4 coding
  agents worked in parallel git worktrees. Each branch was merged by cherry-pick, verified and pushed.
- **Review.** Reviewer agents found real bugs, and every one was fixed:
  - the SDK's alphabetical schema order;
  - a catch-all that made our own bugs retryable;
  - PDF decompression exposure;
  - an eval gate that could never fail.

The log records the mistakes as well as the wins: [AI_LOG.md](docs/AI_LOG.md) and the steering setup in
[AGENTIC_WORKFLOW.md](docs/AGENTIC_WORKFLOW.md).

## Lines of code

Measured by [`scripts/loc.sh`](scripts/loc.sh), which runs `cloc` 2.12 and counts code lines only (no
blanks, no comments). It excludes tests, build files, `package-info.java`, `main.tsx`, CSS and JSON. Prompt
text is not code, so it is reported on its own line.

| Tier | Component | Budget (SDD §16) | Measured |
|---|---|---|---|
| Core | Models | 90 | 311 |
| Core | AI client + prompt code | 170 | 444 |
| Core | Pipeline | 70 | 198 |
| Core | UI components | 200 | 363 |
| | **Core total** | **~530** | **1,316** |
| Supporting | Input | 110 | 315 |
| Supporting | Validation | 120 | 239 |
| Supporting | Render | 50 | 178 |
| Supporting | Eval | 120 | 357 |
| Supporting | API + CLI + config + main | 140 | 567 |
| | **Supporting total** | **~540** | **1,656** |
| Boilerplate | `types.ts` | – | 81 |
| Not code | Prompt text (`prompts/*.txt`) | – | 125 lines |

**This is over the brief's 200–500 guidance:** about 1.3k lines of core code and about 3k in total. A typed
Java/Spring + React stack costs lines by itself: records with schema descriptions, constructor injection
and a typed API client. The extra lines buy the things reviewers can check:

- quote grounding and id validation (239)
- a rubric eval harness (357)
- strict input handling with PDF limits and type detection (315)
- RFC 9457 errors with a stable catalogue, a CLI with exit codes, and validated config (567)
- an offline mock mode
- an escaped Markdown export (178)

A minimal 500-line version would be one script plus a page. It would call the API, print stories and drop:

- quote verification
- the eval harness
- mock mode, so reviewers would need a key
- the error catalogue and the CLI
- the input limits

That would leave the grounding promise unchecked. The decision was to report the overrun honestly instead of
cutting MUST or SHOULD features ([SDD §16](docs/SDD.md#16-loc-budget-d-10)).

## Samples

| # | Input | Backlog | Use case | Traps | Rubric |
|---|---|---|---|---|---|
| 1 | [`01-pocketly-sprint-planning.md`](samples/inputs/01-pocketly-sprint-planning.md) | [`01-pocketly`](samples/backlogs/01-pocketly.backlog.json) | A | duplicate bug, partial overlap, 3-way timeout conflict, vague threshold, small talk, injection | [18 checks](samples/rubrics/sample-1.json) |
| 2 | [`02-careslot-booking-prd.pdf`](samples/inputs/02-careslot-booking-prd.pdf) | [`02-careslot`](samples/backlogs/02-careslot.backlog.json) | B | duplicate + new detail, internal conflict, vague "insurance", out-of-scope items, injection | [25 checks](samples/rubrics/sample-2.json) (1 advisory) |
| 3 | [`03-platform-requests-slack.txt`](samples/inputs/03-platform-requests-slack.txt) | [`03-devplatform`](samples/backlogs/03-devplatform.backlog.json) | C | duplicate + priority signal, team conflict, vague "CI faster", ownership gap, bot injection | [17 checks](samples/rubrics/sample-3.json) |

What good output looks like for each sample: [TESTING.md](docs/TESTING.md#samples-and-what-good-output-looks-like).

## Project layout

```
backend/     Spring Boot 4.2.1, Java 25 (com.smartbacklog: api, cli, pipeline, input, ai, model,
             validation, render, eval, config); prompts in src/main/resources/prompts/
frontend/    React 19 + TypeScript 7 + Vite 8; oxlint; Vitest
samples/     inputs/, backlogs/, rubrics/, mock-responses/ (hand-written fixtures), expected/ (live runs, T-14)
docs/        specification, design, testing, prompts, AI log (table below); research/
scripts/     mvn.sh (Maven via Docker when no JDK), run-cli.sh, run-samples.sh, loc.sh
Dockerfile   node build -> maven package -> temurin 25 JRE, non-root (uid 10001)
.github/     workflows/ci.yml
```

## Documentation

| Doc | Contents |
|---|---|
| [BRIEF](docs/BRIEF.md) | The assignment, verbatim |
| [REQUIREMENTS](docs/REQUIREMENTS.md) | Problem, use cases, FR/NFR ids, brief-compliance matrix |
| [SDD](docs/SDD.md) | Full design: schema, API, AI integration, prompts, validation, config, LOC budget |
| [ARCHITECTURE](docs/ARCHITECTURE.md) | Components, dependency rules, decisions, deployment, mock vs live |
| [DATAFLOW](docs/DATAFLOW.md) | Sequence diagrams, stage table with failure modes, untrusted-data handling |
| [PROMPTS](docs/PROMPTS.md) | Full prompts, technique rationale, schema order, versioning, iteration log |
| [TESTING](docs/TESTING.md) | Test pyramid, samples and good output, eval results, system check, negative checks |
| [REFLECTION](docs/REFLECTION.md) | What worked, what didn't, trade-offs, future work |
| [AI_LOG](docs/AI_LOG.md) · [AGENTIC_WORKFLOW](docs/AGENTIC_WORKFLOW.md) | How AI was used to build this |
| [TASKS](docs/TASKS.md) · [IMPLEMENTATION_PLAN](docs/IMPLEMENTATION_PLAN.md) | Task queue with evidence notes; staged parallel plan and its execution summary |
| [research/](docs/research/) | SDK, stack and domain research; [00-decisions](docs/research/00-decisions.md) (D-01 … D-21) |
