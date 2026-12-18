# Smart Backlog Assistant

The Smart Backlog Assistant turns one source document plus an optional existing backlog into a backlog
increment a team can review. The source can be meeting notes, a PRD or a chat export, as `.md`, `.txt` or
`.pdf`, and the backlog is JSON. The increment has a requirement summary in which every requirement
carries a verbatim quote from the source, INVEST user stories with Given/When/Then acceptance criteria, a
MoSCoW priority with a one-sentence rationale, a category and a size. It also compares the new work with
the existing backlog (duplicates, conflicts, gaps, suggested updates) and lists open questions instead of
guessing. Claude does the semantic work in one structured-output call. Deterministic code then checks the
model's output (quotes really occur in the source, ids exist, caps hold) and reports what it finds next to
the result. There is a React UI and a CLI, both served by one Spring Boot app, and the app runs without an
API key in mock mode.

## Project status

> **Status:** the specification is complete and the scaffold builds. Implementation has not started; it
> follows [`docs/TASKS.md`](docs/TASKS.md) (T-01 … T-16). Sections that depend on unbuilt work carry a
> `Status: pending T-xx` note. Nothing below claims a feature works until its task is ticked.

| Area | State |
|---|---|
| Brief, requirements, design, task plan | Done: [BRIEF](docs/BRIEF.md), [REQUIREMENTS](docs/REQUIREMENTS.md), [SDD](docs/SDD.md), [TASKS](docs/TASKS.md), [decisions](docs/research/00-decisions.md) |
| Research (SDK, stack, domain and prompting) | Done: [`docs/research/`](docs/research/) |
| Samples (3 inputs, 3 backlogs, 3 rubrics) | Done: [`samples/`](samples/README.md) |
| Scaffold (Maven, Vite, Dockerfile, compose, CI) | Builds: `./mvnw -B verify`, frontend build/test/lint, `docker build` and a compose smoke test (`/actuator/health` UP) all passed |
| Pipeline, AI client, API, CLI, UI, eval | Pending: T-01 … T-13 |
| Live recordings, prompt experiments, final docs | Pending: T-14 … T-16 |

Milestones: M1 mock CLI end to end (T-07) · M2 REST API (T-09) · M3 `docker compose up` reviewer path
and green CI (T-13) · M4 submission (T-16). None is reached yet.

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

## Quick start (Docker, no API key needed)

> Status: pending T-13. Today the image builds and serves the scaffold's placeholder page, and
> `/actuator/health` reports UP. The analysis UI and API arrive in T-09 … T-12.

```bash
cp .env.example .env          # optional: add ANTHROPIC_API_KEY to use live mode
docker compose up --build
# open http://localhost:8080
```

You only need Docker, not a JDK or Node. Without `ANTHROPIC_API_KEY` the app starts in **mock mode**: it
logs a WARN line, the UI shows a "Mock mode" badge, and each response is labelled `"mode": "mock"`
(D-20). Mock mode replays responses recorded from real runs of the three samples, matched by a SHA-256 of
the normalized input. Any other input gets a generic placeholder result.

> Status: pending T-14. Until the live runs are recorded, every input in mock mode returns the generic
> placeholder, so the eval scores stay low.

**Live mode:** put `ANTHROPIC_API_KEY=sk-ant-…` in `.env` and restart. The default model is
`claude-opus-5-5`; change it with `APP_AI_MODEL`. Each run reports its token use and an estimated cost.

## CLI

> Status: pending T-07 (CLI) and T-10 (`--eval`).

The CLI runs the same pipeline as the UI (D-04, D-19). `scripts/run-cli.sh` uses a local JDK 25 when one
is on the PATH and falls back to Docker otherwise. Run it from the repo root:

```bash
scripts/run-cli.sh --input=samples/inputs/01-pocketly-sprint-planning.md \
                   --backlog=samples/backlogs/01-pocketly.backlog.json --out=out/sample-1
# writes out/sample-1/result.json, stories.md, run-log.txt

scripts/run-cli.sh --eval --out=out/eval      # runs all 3 samples and scores them against samples/rubrics/
```

In Docker mode the script runs `docker compose run --build`, so the image always matches your checkout.
You can also call compose directly: `docker compose run --rm app --input=samples/inputs/01-pocketly-sprint-planning.md
--backlog=samples/backlogs/01-pocketly.backlog.json --out=out/sample-1`. The samples are baked into the image
and `./out` is mounted at `/app/out`. On Linux, run `mkdir -p out && chmod 777 out` first, because the
container user is uid 10001. `scripts/run-cli.sh` runs the container as your own user, so it does not need this.

| Arg | Meaning |
|---|---|
| `--input=<file>` | Source document (`.md`, `.markdown`, `.txt`, `.pdf`); required unless `--eval` |
| `--backlog=<file>` | Backlog JSON (optional) |
| `--out=<dir>` | Output directory (default `out/<input name>`, or `out/eval`) |
| `--eval [--min-score=<0..1>]` | Score every sample; exit 5 if any falls below the threshold (default 1.0) |

Exit codes: 0 success · 1 internal error · 2 usage error · 3 input rejected · 4 AI failure · 5 eval
below threshold. On failure the CLI prints `ERROR <slug>: <detail>` and writes no partial files (SDD §5.4).

**Native run (JDK 25 + Node 24)**, pending T-09 / T-11 beyond the scaffold: `cd backend && ./mvnw
spring-boot:run` serves the API on :8080, and `cd frontend && npm ci && npm run dev` serves the UI on
http://localhost:5173, proxying `/api` to :8080.

## Features

| Feature | Tier | Requirement | Status |
|---|---|---|---|
| Upload or paste `.md`/`.txt`/`.pdf`; local PDF text extraction | Core | FR-01, FR-02 | pending T-02 |
| Optional backlog JSON with clear 400s on bad input | Core | FR-03 | pending T-02 |
| User stories, Given/When/Then criteria, MoSCoW priority, category, estimate | Core | FR-04 … FR-06 | pending T-04, T-08 |
| Requirement summary with verbatim quotes; backlog analysis; open questions | Core | FR-07, FR-08 | pending T-04, T-08 |
| One Claude call via the official Java SDK with structured outputs | Core | FR-09 | pending T-08 |
| Versioned prompts, id-tagged inputs, untrusted-content policy | Core | FR-10 | pending T-04 |
| React UI and CLI over the same pipeline | Core | FR-13, FR-14 | pending T-07, T-11, T-12 |
| RFC 9457 errors, CLI exit codes, one log line per stage | Core | NFR-02, NFR-03 | pending T-06, T-09 |
| Offline mock mode | Bonus (D-07) | FR-16 | pending T-05, T-14 |
| B1 quote-grounding check (`VERIFIED`/`FUZZY`/`NOT_FOUND`) | Bonus | FR-11 | pending T-03 |
| B2 id integrity, caps, injection tripwire | Bonus | FR-12 | pending T-03 |
| B3 deterministic eval harness `--eval` | Bonus | FR-17 | pending T-10 |
| B4 tokens, latency and estimated cost per run | Bonus | FR-18 | pending T-06 |
| B5 Markdown export | Bonus | FR-19 | pending T-07, T-12 |
| B6 prompt versioning (`promptVersion` in every result) | Bonus | FR-10 | pending T-04 |
| B7 GitHub Actions CI in mock mode | Bonus | NFR-10 | scaffold workflow exists; eval step pending T-13 |
| One-command Docker run | Bonus (D-08) | NFR-01 | scaffold builds; full path pending T-13 |

## Architecture

AI runs at exactly one point at runtime: `LiveBacklogAiClient` calling the Anthropic Messages API (red).
Everything else is deterministic Java or TypeScript.

```mermaid
flowchart LR
  UI["React SPA"] -->|"multipart upload"| API["AnalyzeController"]
  CLI["CliRunner"] -->|"files from disk"| PIPE
  CLI -->|"--eval"| EVAL["EvalRunner + rubrics"] --> PIPE
  API --> PIPE["AnalysisPipeline"]
  PIPE -->|"1 bytes"| IN["DocumentReader + BacklogParser"]
  IN -->|"2 text + backlog"| PB["PromptBuilder, prompts v1"]
  PB -->|"3 system + user message"| AIC{{"BacklogAiClient"}}
  AIC --> LIVE["LiveBacklogAiClient"]:::ai
  LIVE -->|"4 one Messages call"| CLAUDE[("Claude API, claude-opus-5-5")]:::ai
  AIC --> MOCK["MockBacklogAiClient, recorded fixtures"]
  AIC -->|"5 BacklogResult + usage"| VAL["ResultValidator"]
  VAL -->|"6 ValidationReport"| PIPE
  PIPE -->|"7 result + validation + meta"| API
  PIPE --> REN["MarkdownRenderer"]
  classDef ai fill:#ffd6d6,stroke:#c00,stroke-width:2px
```

**Data flow:** (1) the UI or CLI hands the pipeline raw bytes. (2) The input stage detects the type,
extracts PDF text with PDFBox, normalizes it, enforces size limits and parses the backlog. (3) The prompt
builder wraps the document and backlog in XML tags carrying random ids. (4) Claude returns JSON bound to
the `BacklogResult` record; in mock mode a recorded fixture stands in. (5–6) The validator checks quotes,
ids and caps and reports its findings without changing the result. (7) The response combines `result`,
`validation` and `meta` (tokens, cost, stage timings). Full detail: [ARCHITECTURE](docs/ARCHITECTURE.md),
[DATAFLOW](docs/DATAFLOW.md), SDD §3.

## Samples

| # | Input | Backlog | Use case | Traps | Rubric |
|---|---|---|---|---|---|
| 1 | [`01-pocketly-sprint-planning.md`](samples/inputs/01-pocketly-sprint-planning.md) | [`01-pocketly`](samples/backlogs/01-pocketly.backlog.json) | A | duplicate bug, partial overlap, 3-way timeout conflict, vague threshold, small talk, injection | [18 checks](samples/rubrics/sample-1.json) |
| 2 | [`02-careslot-booking-prd.pdf`](samples/inputs/02-careslot-booking-prd.pdf) | [`02-careslot`](samples/backlogs/02-careslot.backlog.json) | B | duplicate + new detail, internal conflict, vague "insurance", out-of-scope items, injection | [25 checks](samples/rubrics/sample-2.json) (1 advisory) |
| 3 | [`03-platform-requests-slack.txt`](samples/inputs/03-platform-requests-slack.txt) | [`03-devplatform`](samples/backlogs/03-devplatform.backlog.json) | C | duplicate + priority signal, team conflict, vague "CI faster", ownership gap, bot injection | [17 checks](samples/rubrics/sample-3.json) |

What good output looks like for each sample: [TESTING.md](docs/TESTING.md#samples-and-what-good-output-looks-like).

## How it was tested

> Status: pending T-01 … T-14. The plan is fixed. No results exist yet.

- **Offline automated tests:** unit and component (JUnit 6), the AI adapter against WireMock (request
  shape; refusal, truncation, 4xx/5xx and timeout mapping), `@WebMvcTest`, and Vitest for the UI.
- **Eval harness:** `--eval` scores each sample against its rubric. Mock mode replays the recordings
  deterministically, and CI runs it that way.
- **Manual verification:** a live run per sample, every story read against the source, plus negative
  checks (scanned PDF, malformed backlog, oversize file, no key).

Strategy, rubrics and the results table: [TESTING.md](docs/TESTING.md).

## Prompt engineering highlights

- **Quote-first grounding in one call:** the schema puts `summary.keyRequirements` (each with a verbatim
  quote) before `stories`, so the model extracts its evidence before it writes stories. Code then verifies
  every quote.
- **Permission not to know:** gaps go to `openQuestions` and `assumptions`, not into invented criteria.
- **Injection hardening:** inputs sit in XML tags with random per-request ids, the system prompt carries an
  untrusted-content policy, and a regex tripwire checks that the model reported each injection.
- **Backlog rules:** no story for a requirement the backlog already covers. Conflicts are raised, never
  settled by the model.
- **Measured, not asserted:** versioned prompt files, a `v0` control prompt for ablation, and an iteration
  log that records only real eval results.

Full prompts, the rationale for each technique with citations, and the iteration log: [PROMPTS.md](docs/PROMPTS.md).

## How AI was used in development

Claude Code (Claude Opus 5.5) transcribed the brief, asked the clarifying questions, ran three parallel
research subagents, drafted the decisions and the spec, generated the scaffold and set up the agent
steering. The human made the product choices (stack, interface, AI provider). The log also records what
the AI caught, for example a stale SDK version in a bundled reference and Opus 5.5 rejecting forced
`tool_choice`. See [AI_LOG.md](docs/AI_LOG.md) and [AGENTIC_WORKFLOW.md](docs/AGENTIC_WORKFLOW.md).

## Project layout

```
backend/     Spring Boot 4.2.1, Java 25 (com.smartbacklog: api, cli, pipeline, input, ai, model,
             validation, render, eval, config); prompts in src/main/resources/prompts/
frontend/    React 19 + TypeScript 7 + Vite 8; oxlint; Vitest
samples/     inputs/, backlogs/, rubrics/, expected/ (live recordings), mock-responses/ (fixtures)
docs/        BRIEF, REQUIREMENTS, SDD, TASKS, research/, and the docs linked below
scripts/     mvn.sh (Maven via Docker when no JDK), run-cli.sh, loc.sh
Dockerfile   node build -> maven package -> temurin 25 JRE, non-root
```

## Configuration

Every setting is an environment variable (Spring relaxed binding). The API key only ever comes from the
environment. Full table: SDD §13.

> Status: `application.yml` and `.env.example` already carry these keys and defaults; `AppProperties`,
> which binds and validates them, arrives in T-01.

| Env var | Default | Purpose |
|---|---|---|
| `ANTHROPIC_API_KEY` | unset | Set it for live mode; leave it unset for mock mode |
| `ANTHROPIC_BASE_URL` | `https://api.anthropic.com` | SDK endpoint |
| `APP_AI_MODE` | `auto` | `auto` (live if a key is present), `live`, `mock` |
| `APP_AI_MODEL` | `claude-opus-5-5` | Model id |
| `APP_AI_EFFORT` | `medium` | `low`, `medium`, `high`, `xhigh`, `max` |
| `APP_AI_MAX_TOKENS` | `16000` | Output cap; hitting it is a 502 `ai-output-truncated` |
| `APP_AI_TIMEOUT` / `APP_AI_MAX_RETRIES` | `PT5M` / `2` | SDK request timeout and retries |
| `APP_AI_FALLBACKS_ENABLED` | `true` | Server-side model fallbacks (beta) |
| `APP_AI_PROMPT_VERSION` | `v1` | Selects `prompts/system-<v>.txt` and `user-<v>.txt` |
| `APP_AI_PRICE_{INPUT,OUTPUT,CACHE_WRITE,CACHE_READ}_PER_MTOK` | `4.00`, `20.00`, `5.00`, `0.20` | USD per million tokens for the cost estimate |
| `APP_LIMITS_MAX_FILE_BYTES` / `_MAX_BACKLOG_BYTES` | `5MB` / `1MB` | Upload limits (413 on breach) |
| `APP_LIMITS_MAX_DOCUMENT_CHARS` / `_MAX_BACKLOG_ITEMS` | `150000` / `200` | Content limits (413, never truncated) |
| `APP_SAMPLES_DIR` | auto-detect `./samples` or `../samples`; `/app/samples` in Docker | Samples, rubrics, fixtures |
| `LOGGING_STRUCTURED_FORMAT_CONSOLE` | unset | Set `ecs` for JSON logs |
| `SERVER_PORT` | `8080` | HTTP port |

## Lines of code

The brief suggests 200–500 lines. A Java + React app carries unavoidable boilerplate, so D-10 budgets about
500 lines of **core** logic (models, AI client and prompt code, pipeline, UI components) and reports the
**supporting** code (input, validation, render, eval, API, CLI) separately. The design estimate is about
530 core and 1,070 total, which is over the guidance. The measured figure will be reported here as it
stands. Method: `scripts/loc.sh`, which runs `cloc` over code lines and excludes tests, build files,
`package-info.java`, CSS and JSON (SDD §16). Prompt text (`prompts/*.txt`) is not code: the script reports it
on its own line, outside both tiers.

> Status: pending T-13 / T-16. Measured: core `TBD`, supporting `TBD`, prompt text `TBD`.

## Documentation

| Doc | Contents |
|---|---|
| [ARCHITECTURE](docs/ARCHITECTURE.md) | Components, dependency rules, decisions, deployment, mock vs live |
| [DATAFLOW](docs/DATAFLOW.md) | Sequence diagrams, stage table with failure modes, untrusted-data handling |
| [PROMPTS](docs/PROMPTS.md) | Full prompts, technique rationale, schema order, iteration log |
| [TESTING](docs/TESTING.md) | Test pyramid, samples and good output, eval harness, manual checks, results |
| [AI_LOG](docs/AI_LOG.md) · [AGENTIC_WORKFLOW](docs/AGENTIC_WORKFLOW.md) | How AI was used to build this |
| [REFLECTION](docs/REFLECTION.md) | What worked, what to improve, trade-offs, future work (pending T-16) |
