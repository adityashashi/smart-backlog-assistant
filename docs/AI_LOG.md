# AI usage log

How AI was used to build this project, as the brief asks ("Show how AI was used in your development
process"; "Document any AI tools you used to help refine your problem statement"; "Include any AI
assistance used in design phase"). The agent setup itself (CLAUDE.md files, reviewer agents, skills,
hooks) is described in [AGENTIC_WORKFLOW.md](AGENTIC_WORKFLOW.md).

**Tool:** Claude Code with Claude Opus 5.5 (`claude-opus-5-5`) for every entry so far. Subagents are
Claude Code subagents running the same model.

Entries are factual and in order. Implementation entries are appended per task (TASKS.md step 4).

## Entries

### 2026-12-18 · Problem definition

- **Task:** turn the assignment into a written brief and settle the open choices.
- **What AI produced:** Claude Code read five screenshots of the assignment and transcribed them into
  [`BRIEF.md`](BRIEF.md). It inspected the developer's earlier spec-driven repo to reuse its steering
  conventions. It asked 3 clarifying questions: stack, interface and AI provider.
- **Human decisions:** Spring Boot + React + Anthropic, together with the "CLI + Streamlit UI" interface
  option.
- **AI catch:** Claude flagged that Streamlit is Python-only, so it cannot sit on a Spring Boot backend.
  This was resolved as a React UI plus a Spring Boot CLI mode (D-03, D-04).

### 2026-12-18 · Environment check

- **Finding:** the dev machine has no JDK. That led to Docker-first builds and a Docker-first reviewer
  path, with the native JDK path documented as secondary (D-08).

### 2026-12-18 · Research

- **Task:** three research subagents ran in parallel: Anthropic Java SDK, Spring Boot/React stack
  versions, and domain + prompt engineering.
- **What AI produced:** [`research/01-anthropic-java-sdk.md`](research/01-anthropic-java-sdk.md),
  [`02-stack.md`](research/02-stack.md) and [`03-domain-and-prompting.md`](research/03-domain-and-prompting.md),
  with versions verified against Maven Central, npm and the official docs.
- **Notable catches and corrections:**

| # | Finding | Effect |
|---|---|---|
| 1 | The bundled SDK reference listed `anthropic-java` 3.3.0; Maven Central's latest was 3.24.0 (released 2026-12-16) | Pinned 3.24.0 (D-11) |
| 2 | Spring Boot 4 renamed `spring-boot-starter-web` to `spring-boot-starter-webmvc` | Used the new starter and its `-test` companion |
| 3 | typescript-eslint does not support TypeScript 7 | The frontend uses oxlint, not ESLint |
| 4 | Opus 5.5 rejects forced `tool_choice` | Structured outputs instead of tool use (D-13) |
| 5 | Structured outputs cap optional fields at 24 | Every schema field is required; `""`/`[]` mean none (D-15) |
| 6 | OkHttp 5 `mockwebserver3` clashes with the SDK's OkHttp 4.12.0 | WireMock standalone for adapter tests |
| 7 | Research recommended local PDF extraction so quotes can be grounded | PDFBox extraction, sent as text (D-14) |
| 8 | Research recommended one call with requirements-first field order over a two-step pipeline | Single call (D-13); two-step listed as future work |

### 2026-12-18 · Decisions

- Research findings and the developer's choices were consolidated into
  [`research/00-decisions.md`](research/00-decisions.md) (D-01 … D-21). Each row records who decided it:
  the user, or Claude from research.

### 2026-12-18 · Design

- **Task:** an SDD subagent wrote [`REQUIREMENTS.md`](REQUIREMENTS.md), [`SDD.md`](SDD.md) and
  [`TASKS.md`](TASKS.md).
- **AI review:** it raised 10 spec concerns. They were resolved as follows:
  - camelCase JSON fields and uppercase enums everywhere
  - `app.*` property names
  - Validation flags problems and never mutates the model output
  - The live client moved after the CLI, so the first milestone (M1) needs no API key
  - No automatic retry on `max_tokens`
  - `system-v0` kept as the E1 ablation baseline
  - The estimated LOC (~1,070 total, ~530 core) exceeds the 200–500 guidance and will be reported honestly
  - Use case C's story range aligned to the rubric (3–6)
  - Some SDK behaviour is UNVERIFIED, notably whether the generated JSON schema keeps the record field
    order that D-15's quote-first grounding relies on. Each such item has a stated fallback and a test
    task (SDD §17.2; `SchemaShapeTest` in T-08)
  - `scripts/run-cli.sh` runs from the repo root, so sample resolution (`app.samples-dir`) checks both
    `./samples` and `../samples`, working from the repo root and from `backend/` (SDD §13)

### 2026-12-18 · Scaffolding

- **Task:** a scaffold subagent generated the Maven and Vite skeleton, Dockerfile, compose file, CI
  workflow and scripts.
- **Verified by running:** `./mvnw -B verify`, the frontend build, test and lint, `docker build`, and a
  compose smoke test (`/actuator/health` UP).
- **Findings:** `eclipse-temurin:25-jre` has no `curl` or `wget`, so compose has no healthcheck.
  palantir-java-format works on JDK 25, so Spotless stays.

### 2026-12-18 · Steering setup

- A subagent set up the CLAUDE.md files, reviewer agents, skills and hooks that guide the implementation
  sessions. See [AGENTIC_WORKFLOW.md](AGENTIC_WORKFLOW.md).

### 2026-12-19 · Reconciliation pass

- **Tool / model:** Claude Code, claude-opus-5-5 (integrator subagent)
- **Prompt or task:** "reconcile mismatches between the parallel agents' outputs, cross-check every doc,
  prove everything still builds; do not implement features, do not commit."
- **What AI produced:** fixes to the scaffold and docs that the parallel agents had left inconsistent:
  - `application.yml` rewritten to SDD §13: `app.ai.mode: auto`, `fallbacks-enabled`, `app.ai.price.*`,
    `max-file-bytes`/`max-backlog-bytes`/`max-document-chars`, `samples-dir`, multipart 5MB/7MB, swallow
    8MB, `logging.pattern.level`. It replaced the old `max-input-chars` and `pricing.models` keys.
    `.env.example` now lists every SDD §13 variable.
  - The Dockerfile bakes `samples/` into the image (it had been excluded in `.dockerignore`), sets
    `APP_SAMPLES_DIR` and creates `/app/out`. Compose mounts `./out` instead of a read-only samples
    mount and forwards mode, model, effort, prompt version and fallbacks. `run-cli.sh` uses
    `docker compose run --build`.
  - `ci.yml` follows SDD §15.4: push and pull_request triggers, `spotless:check` after `verify` with
    `continue-on-error`, a guarded eval step and artifact upload, and a `docker` job. Actions are
    pinned to the latest majors.
  - SDD §15.2 and §17.2: the curl/wget and palantir items are marked resolved. D-10, SDD §16,
    `loc.sh` and the README now agree that prompt text is reported on its own line, outside code
    LOC. D-20 is refined with `auto`.
  - The prompts README, T-01, T-13, the `implement-task` skill (requires a baseline commit),
    `run-eval`, `prompt-iteration`, ARCHITECTURE and samples/README were updated to match.
- **What the human changed or rejected:** pending review.
- **Evidence:** `scripts/mvn.sh -B verify` → `Tests run: 1, Failures: 0, Errors: 0` BUILD SUCCESS;
  frontend lint/typecheck/test/build exit 0; `docker build -t sba-check .` exit 0. In the image, `id` →
  `uid=10001(app)`, `/app/samples` holds `rubrics/`, and `/actuator/health` → `"status":"UP"`.

<!-- Append implementation entries below, one per task session (TASKS.md step 4). -->

## Entry template

```markdown
### YYYY-MM-DD · <phase or T-xx: summary>

- **Tool / model:** Claude Code, claude-opus-5-5 (subagent: <name> if any)
- **Prompt or task:** <the request, quoted or summarized; link the session or commit>
- **What AI produced:** <files, tests, findings>
- **What the human changed or rejected:** <edits, overrides, decisions; "none" if accepted as is>
- **Evidence:** <commit, test output, eval report, PR comment>
```

## Mistakes caught

Mistakes the AI made during implementation that review, tests or the human caught, appended as they
happen. Catches from before implementation (stale versions, incompatible options) are listed under
Research and Problem definition above.

| Date | Task | Mistake | Caught by | Fix |
|---|---|---|---|---|
| | | | | |
