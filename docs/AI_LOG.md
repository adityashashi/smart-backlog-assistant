# AI usage log

How AI was used to build this project, as the brief asks ("Show how AI was used in your development
process"; "Document any AI tools you used to help refine your problem statement"; "Include any AI
assistance used in design phase"). The agent setup itself (CLAUDE.md files, reviewer agents, skills,
hooks) is described in [AGENTIC_WORKFLOW.md](AGENTIC_WORKFLOW.md).

**Tool:** Claude Code with Claude Opus 5.5 (`claude-opus-5-5`) for every entry. Subagents are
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

### 2026-12-19 · Implementation plan r1 → r2 (plan challenge)

- **Tool / model:** Claude Code, claude-opus-5-5 (orchestrator, plus an independent plan-review subagent)
- **Prompt or task:** write a staged, parallel implementation plan over TASKS.md; then have a separate agent
  challenge plan r1 before any code was written.
- **What AI produced:** plan r1, then a review that found **3 blockers and 6 major issues**:
  - Blocker: T-09 needed T-07's files.
  - Blocker: T-04 needed T-02's `canonicalJson`.
  - Blocker: the `implement-task` skill contradicted the parallel workflow.
  - Major: the stage-1 contract list was incomplete, and `main()` had two owners.
  - Major: the synthetic fixtures were mislabelled as "recorded".
  - Major: review was scheduled after the docs, which would have left stale counts.
  - Major: commit-attribution risk, and a worktree memory and port risk.

  These led to plan r2: files moved between tasks, the contract list completed, T-17 added, review placed
  before docs, a 4-worker cap, and Docker checks only on `main`.
- **What the human changed or rejected:** approved r2.
- **Evidence:** [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md) revision log; commit `9753e0a`.

### 2026-12-19 · Execution: contract-first stage, then parallel worktree agents

- **Tool / model:** Claude Code, claude-opus-5-5 (orchestrator + up to 4 coding subagents)
- **Prompt or task:** execute plan r2.
- **What AI produced:**
  - **Stage 1:** T-01 plus every shared type and stub, so later tasks compiled against real signatures
    (`d3bead7`).
  - **Later stages:** up to 4 parallel coding agents, each in its own git worktree under
    `.claude/worktrees/`. The orchestrator merged each branch by cherry-pick onto `main`, ran the full
    verification after every merge, and pushed after every merge.
  - **Task commits:** T-01 … T-13 and T-17 each landed as one `T-xx:` commit. T-14 and T-15 stay open (no
    API key).
- **What the human changed or rejected:** none.
- **Evidence:** `git log --oneline`; the T-13 Notes in [TASKS.md](TASKS.md) hold the container check.

### 2026-12-19 · Final code review and fixes

- **Tool / model:** Claude Code, claude-opus-5-5 (`code-review` skill: Standards and Spec axes in parallel
  subagents, plus an independent reviewer given only the code and the spec)
- **Prompt or task:** review everything since baseline `1af1bc7`.
- **What AI produced:** the findings listed under (e) in "Mistakes caught" below. They were fixed on 4
  parallel fix branches, merged as the `fix(…)` and `refactor(…)` commits `4814243` … `f35cd2b`. Rubric semantics were proven unchanged: the old and new jars were run over
  failing fixtures, and all 60 checks passed and failed exactly as before.
- **What the human changed or rejected:** none.
- **Evidence:** commits `c375bcf` … `f35cd2b`; [TESTING.md](TESTING.md#mock-eval).

### 2026-12-19 · Human decisions during implementation

- **Stack:** Spring Boot + React + Anthropic (made in the spec phase, kept).
- **Public GitHub repo,** with every merged commit pushed.
- **Pushes:** the agent guard hook blocked `git push` until the user explicitly authorised pushes
  (`1f7d332`). Force pushes remain blocked.
- **Commit attribution:** set to empty (`26e04c8`), so commits carry no tool trailer. AI use is documented
  here instead.

### 2026-12-19 · T-16 documentation (keyless parts)

- **Tool / model:** Claude Code, claude-opus-5-5 (docs subagent)
- **Prompt or task:** finish the docs without claiming any result that was not produced.
- **What AI produced:**
  - Rewrote the README, TESTING and REFLECTION.
  - Added these AI_LOG entries.
  - Checked that the PROMPTS.md copies match the prompt files byte for byte.
  - Re-baselined SDD §16 with the measured LOC.
  - Fixed stale references left by the review fixes.
  - Checked the REQUIREMENTS §6 evidence row by row.
  - Re-ran the mock eval (`APP_AI_MODE=mock scripts/run-cli.sh --eval`): exit 0, 18/18, 24/24 (+1/1),
    17/17.
- **What the human changed or rejected:** pending review.
- **Evidence:** the `docs:` commits after `f35cd2b`.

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
| 2026-12-19 | Plan | Plan r1 had 3 blockers and 6 major issues (cross-task file dependencies, two owners for `main()`, fixtures called "recorded", review after docs) | Independent plan-review agent | Plan r2 ([revision log](IMPLEMENTATION_PLAN.md#revision-log)) |
| 2026-12-19 | T-08 | (a) The SDK's schema generator emits properties alphabetically, which would have put `stories` before the grounded `summary` and undone quote-first grounding (D-15) | `SchemaShapeTest` | The client reorders each object's `properties` and `required` to record-component order (SDD §17.2) |
| 2026-12-19 | Merge | (b) The orchestrator's `AiConfig` wiring used the wrong variable name and missed an import | Compile step | Corrected before merge |
| 2026-12-19 | T-08 | (c) AI-integration reviewer verdict **FAIL**: an undocumented `Effort.of` call, undocumented SDK calls in the schema reorder, unpinned prompt files, missing error-mapping tests | `ai-integration-reviewer` | `d3c65b5`: calls documented in research 01, prompt hashes pinned in `PromptBuilderTest`, mapping tests added |
| 2026-12-19 | CI | (d) The first GitHub CI runs failed: `AppPropertiesTest` read the process environment, and CI sets `APP_AI_MODE=mock` | GitHub Actions | `fde34dd`: the test is isolated from the environment |
| 2026-12-19 | Review | (e) A catch-all turned our own bugs into retryable AI errors | `code-review` + independent reviewer | `4814243`: only SDK exceptions map to AI problem types |
| 2026-12-19 | Review | (e) The CLI exited 2 (usage) on an output-write failure | same | `2b871f6`: exit 1 |
| 2026-12-19 | Review | (e) The README was stale | same | `a2a5638` and the T-16 docs commits |
| 2026-12-19 | Review | (e) PDF decompression-bomb exposure | same | `ec628c6`: 64 MB scratch cache, 500-page cap, named encrypted-PDF error. Extraction is still heap-bound ([REFLECTION](REFLECTION.md)) |
| 2026-12-19 | Review | (e) The CI eval ran at `--min-score=0`, so it could never fail | same | `c375bcf`: default 1.0 |
| 2026-12-19 | Review | (e) The upload limit was defined twice | same | `60f8bad`: multipart limits derived from `app.limits` |
| 2026-12-19 | Review | (e) Model text was unescaped in the Markdown export | same | `3afe3e5`: HTML and unsafe link schemes escaped |
| 2026-12-19 | Review | (e) The UI footer missed cache-write tokens and stage detail | same | `b863136` |
| 2026-12-19 | Review | (e) Duplicated helpers; eval code bloat | same | `9c6c46a`, `3fefb62`, `f35cd2b`, `6ecb1e4` (old and new jars agree on all 60 checks) |
| 2026-12-19 | T-17 | (f) Rubric brittleness: keyword check S1-03 applies to any story mentioning "scheduled" | Writing the hand-written fixtures | Not changed; recorded in [REFLECTION](REFLECTION.md) as a limitation |
