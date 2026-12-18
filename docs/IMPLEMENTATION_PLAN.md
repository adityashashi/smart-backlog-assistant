# Implementation plan

How the spec in `docs/SDD.md` and the 16 tasks in `docs/TASKS.md` become a finished submission, fast and without rework. This plan changes the order of the tasks and decides what runs in parallel. It does not change the spec; the SDD stays the source of truth.

## 1. Ground rules

- **Source of truth:** SDD > TASKS > this plan. If the SDD is silent or wrong, stop, decide, and update the SDD in the same commit as the code.
- **One task = one commit**, message `T-xx: <imperative summary>`. Author: Aditya Shashi `<adityatulip2@gmail.com>`. No trailers, no tool or AI attribution in code, comments or commit messages. The model id appears only in configuration.
- **Naming:** identifiers describe the domain, not the vendor's product (`LiveBacklogAiClient`, not `<Vendor>Client`). `com.anthropic.*` imports stay confined to `ai.LiveBacklogAiClient` and `config.AiConfig` (SDD §3.3).
- **Green on every commit:** `scripts/mvn.sh -B verify`, plus the frontend `lint`, `typecheck`, `test` and `build` whenever the frontend changes. Never commit red.
- **Code style:** small classes, records for data, no speculative abstraction. Comments say *why*, not *what*. Stay inside the SDD §16 LOC budget.
- **Mock first:** everything runs and is tested with no API key (D-20). No API key exists on the dev machine; see §5.

## 2. Execution model

- **Orchestrator** (main session): owns `main`, merges task branches in dependency order, runs the full verification after each merge, ticks TASKS.md and keeps the AI log.
- **Workers** (subagents): each runs in its own **git worktree** (separate `backend/target`, so parallel Maven runs can't collide) on a branch named `task/T-xx`. A worker owns only the files its task lists, follows `.claude/skills/implement-task`, and commits on its branch.
- **Merging:** rebase each branch onto `main` and fast-forward. Files are owned per task, so conflicts are limited to the shared hot spots listed in §4 and are resolved by the orchestrator.
- **Contract first:** stage 1 lands every shared type and seam interface, so stage 2+ workers compile against real signatures instead of guessing.

## 3. Stages

| Stage | Tasks (parallel within a stage) | Gate to leave the stage |
|---|---|---|
| 0 Baseline | Commit spec, steering and scaffold as one baseline commit; create the private GitHub repo | `verify` green; baseline pushed (once GitHub auth exists) |
| 1 Contracts | **T-01** (domain records, `AppProperties`, `AppException`/`ProblemType`) **+ seam signatures**: `ai.BacklogAiClient`, `ai.AiRequest`, `ai.AiResponse`, `ai.RenderedPrompt`, `input.SourceDocument`, `input.DocumentFormat`, `pipeline.AnalysisInput` | Compiles; record JSON round-trip test green |
| 2 Leaves | **T-02** input · **T-03** validation · **T-04** prompt builder + prompts v0/v1 · **FE** T-11 + T-12 frontend, run as one worker against the SDD §4.3/§5.1 contract and a fixture JSON | Each branch green and merged |
| 3 AI clients | **T-05** mock client + `AiConfig` · **T-08** live client: only `LiveBacklogAiClient` + WireMock tests; it adds its `AiConfig` branch after T-05 merges | Both merged; mock is the default with no key |
| 4 Pipeline | **T-06** pipeline, cost, stage logging | Pipeline test with the mock client green |
| 5 Edges | **T-07** CLI + Markdown (M1) · **T-09** REST + ProblemDetail + request ids | M1: `scripts/run-cli.sh --input=… --backlog=…` writes `result.json` and `stories.md` with no key |
| 6 Eval + ship | **T-10** eval harness · **T-13** Docker + CI · **T-14m** synthetic mock fixtures (see §5) | `--eval` runs in mock mode; `docker compose up --build` serves the UI, which analyzes a sample with no key |
| 7 Docs | **T-16** docs finalization, partial (live sections stay marked pending) | Every REQUIREMENTS §6 row points at existing evidence or is marked pending |
| 8 Review | `code-review` skill (since the baseline commit) + an independent reviewer agent given only the code and spec → fix → commit `fix: …` | No unresolved high findings; all checks green; push |

Critical path: 0 → 1 → 2 (T-02/T-03/T-04) → 3 (T-05) → 4 → 5 → 6 → 7 → 8. The frontend worker runs off the critical path from stage 2 on and merges whenever it is done (before stage 6, which needs it for Docker).

## 4. Shared hot spots, with a single owner each

| File | Owner | Others |
|---|---|---|
| `config/AiConfig.java` | T-05 creates it | T-08 adds the live branch after T-05 merges |
| `cli/CliRunner.java` | T-07 creates it | T-10 adds the `--eval` dispatch |
| `SmartBacklogApplication.java` | T-07 (CLI/web switch) | none |
| `application.yml` | T-01 verifies it against SDD §13 | Later tasks only add keys that SDD §13 already lists |
| `docs/TASKS.md`, `docs/AI_LOG.md` | Orchestrator only | Workers report notes in their final message |
| `frontend/src/__fixtures__/analysis.json` | FE worker (built from the SDD §4.3 example) | T-14 replaces it with a live recording later |

## 5. No API key: what changes

- **T-08** is built and tested fully against WireMock (SDD §14.1). The live smoke call is deferred.
- **T-14m** (replacing T-14 for now): hand-authored fixtures for the 3 samples in `samples/mock-responses/`, schema-valid and written to the rubric's "good output" definition. Each fixture file says it is **synthetic** (`"_note"` field or README), and TESTING.md states that the mock eval proves pipeline, validation and scoring mechanics, **not** model quality.
- **T-14 live** and **T-15** (prompt experiments) stay open in TASKS.md, needing a key. PROMPTS.md keeps them as `planned`. Nothing claims a live result.

## 6. Verification per stage

| Area | Command |
|---|---|
| Backend | `scripts/mvn.sh -B verify` (+ `spotless:apply` before commit) |
| Frontend | `cd frontend && npm run lint && npm run typecheck && npm test -- --run && npm run build` |
| M1 smoke | `scripts/run-cli.sh --input=samples/inputs/<s1> --backlog=samples/backlogs/<s1> --out=out/s1` |
| Eval | `scripts/run-cli.sh --eval` (mock) |
| System | `docker compose up --build -d`, then `curl :8080/api/health`, `POST /api/samples/{id}/analyze`, then `docker compose down` |

## 7. Risks

| Risk | Mitigation |
|---|---|
| Parallel Maven runs collide | Worktree per worker (separate `target/`); the shared `sba-m2` cache is read-mostly once warm |
| SDK structured-output schema differs from the records (unverified) | T-08 asserts the request body sent to WireMock; fallback per SDD §17.2 |
| Workers drift from the spec | Contract-first stage 1; `spec-compliance-reviewer` before every merge |
| LOC creep | `scripts/loc.sh` at stages 5 and 8; `code-quality-reviewer` flags it |
| Synthetic fixtures read as real results | Labelled in the fixture, samples README and TESTING.md |
