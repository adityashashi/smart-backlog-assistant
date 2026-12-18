# Implementation plan

How the spec (`docs/SDD.md`) and the task queue (`docs/TASKS.md`) become a finished submission, fast and without rework. The SDD is the source of truth. This plan changes the order of the tasks and decides what runs in parallel.

Revision 2: this version folds in a review that challenged revision 1 (see the end of this file).

## 1. Ground rules

- **Precedence:** SDD > TASKS > this plan. If the SDD is silent or wrong, decide, then update the SDD in the same commit as the code.
- **Commits:**
  - One task = one commit, `T-xx: <imperative summary>`, authored by Aditya Shashi `<adityatulip2@gmail.com>`.
  - No trailers, and no tool or AI attribution in code, comments or commit messages. The model id appears only in configuration.
  - `includeCoAuthoredBy` is off in `.claude/settings.json`, and every merge greps the commit body.
- **Naming:** domain names, not vendor product names. Only `ai.LiveBacklogAiClient` and `config.AiConfig` import `com.anthropic.*` (SDD §3.3).
- **Green on every commit:**
  - Backend: `scripts/mvn.sh -B spotless:apply verify`.
  - Frontend, when it changed: `lint`, `typecheck`, `test` and `build`.
  - Hooks don't run for subagents, so workers run these checks themselves and the merge gate re-runs them.
- **Code:** small classes, records for data, no speculative abstraction. Comments explain *why*. Stay inside the SDD §16 budget.
- **Mock first:** everything runs and is tested without an API key (D-20). No key exists on the dev machine (§5).

## 2. Execution model

- **Orchestrator** (main session):
  - Owns `main`, `docs/TASKS.md` and `docs/AI_LOG.md`.
  - Runs the reviewer agents at merge.
  - Rebases each task branch onto `main`, ticks the task and adds its AI_LOG line by amending that task's commit, so each task keeps one commit, then fast-forwards.
- **Workers** (subagents):
  - Each works in its own git worktree under `.claude/worktrees/` (gitignored) on branch `task/T-xx`.
  - Each owns only the files its task lists, follows `.claude/skills/implement-task` with the overrides below, and commits on its branch.
- **Worker overrides to `implement-task`:**
  - Step 1: dependencies are satisfied by the stage, not by the TASKS ticks.
  - Steps 4 and 7: no subagents; write the tests directly, and leave review to the orchestrator.
  - Step 8: don't touch TASKS.md or AI_LOG.md; report notes in the final message instead.
- **Resource limits:**
  - At most 4 concurrent Maven workers, because the Docker VM has 8 GB. Use narrow `-Dtest=…` while iterating and run the full `verify` once at the end.
  - No `pom.xml` edits by workers: `sba-m2` is shared with no lock across processes. Every dependency is already in the pom.
  - Docker, compose and manual checks run only on `main`, one at a time, because they share the image tag and port 8080.
- **Contract first:** stage 1 lands every shared type and signature, so workers compile against real code instead of guessing.

## 3. Stages

| Stage | Who | Content | Gate |
|---|---|---|---|
| 0 | orchestrator | Baseline commit `1af1bc7`; `.gitignore` worktrees entry; attribution off; GitHub remote | Baseline exists |
| 1 | one worker on `main` | **T-01** plus the contracts in §4, `BacklogParser.canonicalJson` (static, with a determinism test), `samplesDir` auto-detection, the shared test helper `TestData`, and the TASKS/SDD edits in §6 | `verify` green |
| 2 | ≤4 Maven workers + FE | **T-02** (+`SampleCatalog`, `SampleInfo`) · **T-03** (+`MarkdownRenderer` and its golden file) · **T-04 → T-05** (one worker, two commits) · **T-08** (rebased onto T-05 for `AiConfig`) · **FE** T-11 + T-12 (merges any time before stage 5) | Each branch green, reviewed, merged |
| 3 | one worker | **T-06** pipeline, cost, stage logging | Pipeline test with the mock client green |
| 4 | parallel | **T-07** CLI (M1) · **T-09** REST · **T-10** eval (rebased onto T-07 for the `CliRunner` dispatch) · **T-17** synthetic mock fixtures | M1 CLI run with no key; `--eval` in mock mode |
| 5 | orchestrator | **T-13** Docker + CI finish, compose check; push, then CI | `docker compose up --build` serves the UI, which analyzes a sample with no key; CI green |
| 6 | review | The `code-review` skill against base `1af1bc7`, plus an independent reviewer agent given only the code and the spec (checks include why-comments). Fixes are committed as `fix: …`. | No unresolved high findings; all checks green |
| 7 | docs | **T-16** (keyless parts) + the keyless parts of PROMPTS.md | Every REQUIREMENTS §6 row points at existing evidence or is marked pending |

T-14 (live runs) and T-15 (prompt experiments) stay open and need an API key; each will update the docs in its own commit.

## 4. Stage-1 contracts (pinned in code and in the SDD)

- **Input types:**
  - `input.SourceDocument(String name, DocumentFormat format, String text, Integer pages)`.
  - `input.DocumentFormat { MARKDOWN, TEXT, PDF }`, with lowercase wire values.
- **Errors:**
  - `model.AppException(ProblemType type, String detail)` with `retryAfterSeconds` and `with(key, value)` for ProblemDetail properties (SDD §7.4).
  - `model.ProblemType` constants per SDD §5.3, each with `slug()`, `status()`, `title()` and `retryable()`.
- **Configuration:** `config.AppProperties`, the full record tree from SDD §13 (`DataSize`, `Duration` and `BigDecimal` where typed), with `samplesDir` resolved against the repo root or `backend/`.
- **AI seam:** `ai.BacklogAiClient`, `ai.AiRequest`, `ai.AiResponse` exactly as in SDD §7.1, plus `ai.RenderedPrompt(String system, String user, String docTagId, String backlogTagId)` and the mock-fixture record (SDD §7.5).
- **Pipeline input:** `pipeline.AnalysisInput` per SDD §5.2.
- **Signatures, as stubs that throw `UnsupportedOperationException` until their task lands:**
  - `DocumentReader.read(String name, byte[] bytes)` and `readText(String text)`
  - `BacklogParser.parse(byte[] jsonOrNull)`
  - `ResultValidator.validate(…)`
  - `SampleCatalog.list()` and `find(id)`
  - `MarkdownRenderer.render(AnalysisResponse)`
  - `AnalysisPipeline.run(AnalysisInput)`
- **JSON:** inject Spring's `JsonMapper` (Jackson 3) everywhere; no ad-hoc mappers.
- **Test data:** `src/test/java/com/smartbacklog/TestData.java`, holding one valid `BacklogResult` plus matching document text and backlog.
- **Entry point:** `SmartBacklogApplication.main` is owned by T-01, with the CLI/web switch from SDD §3.2.

## 5. No API key

- **T-08** is built and tested entirely against WireMock. The live smoke call moves to T-14.
- **T-17 (new task): synthetic mock fixtures.**
  - Hand-written, schema-valid responses for the 3 samples, with `recordedModel: "hand-written"`.
  - The UI badge and README say **canned**, not "recorded".
  - Fixture keys are computed by code after T-06 (sample 2 is a PDF, so its key depends on extraction), using a throwaway test that is not committed.
  - TESTING.md states that the mock eval proves pipeline, validation and scoring mechanics, **not** model quality.
  - CI keeps `--min-score=0` until T-14.
- **T-14 and T-15** stay open. About $1 of API usage covers T-14 and meets the brief's "manually verify" step with real model output.

## 6. Spec edits in stage 1

- **Move files between tasks in TASKS:**
  - `SampleCatalog` / `SampleInfo`: T-07 → T-02.
  - `MarkdownRenderer`: T-07 → T-03.
  - `canonicalJson`: T-02 → T-01.
  - `samplesDir` detection: T-07 → T-01.
- **Fix dependencies:** T-05 no longer depends on T-04; T-08 depends on T-05 only through `AiConfig`; T-09 depends on T-06, T-02 and T-03; T-11 depends on the SDD contract, not T-09. Add T-17.
- **SDD:** add the §4 signatures above to §3.2/§6/§7.1 where they are missing.
- **Frontend scaffold:** delete the empty `frontend/src/types/` and `frontend/src/api/` folders; the SDD uses `types.ts` and `api.ts`.

## 7. Verification

| Area | Command |
|---|---|
| Backend | `scripts/mvn.sh -B spotless:apply verify` (gate: `spotless:check verify`) |
| Frontend | `cd frontend && npm run lint && npm run typecheck && npm test -- --run && npm run build` |
| M1 | `scripts/run-cli.sh --input=samples/inputs/<s1> --backlog=samples/backlogs/<s1> --out=out/s1` |
| Eval | `scripts/run-cli.sh --eval` (mock) |
| System | `docker compose up --build -d`, then `curl :8080/api/health` and `POST /api/samples/{id}/analyze`, then `docker compose down` |

## 8. Risks

| Risk | Mitigation |
|---|---|
| Maven runs collide or run out of memory | Worktree per worker; ≤4 Maven workers; narrow test runs |
| The SDK's structured-output schema differs from the records (unverified) | T-08 asserts the request body WireMock receives; fallback per SDD §17.2 |
| Workers drift from the spec | Contract-first stage 1; `spec-compliance-reviewer` at every merge |
| LOC creep | `scripts/loc.sh` at stages 4 and 6; `code-quality-reviewer` |
| Synthetic fixtures read as real results | "hand-written" in the fixture, "canned" in the UI and README, disclaimer in TESTING.md |
| Attribution leaks into commits | Setting off; grep at merge |

## Revision log

- **r1 → r2** (an independent plan review, 2026-12-19):
  - **Blockers fixed:** T-09 needed T-07's files; T-04 needed T-02's `canonicalJson`; the `implement-task` skill contradicted the parallel workflow.
  - **Major fixes:** the stage-1 contract list was incomplete; `main()` had two owners; synthetic fixtures were mislabelled as "recorded"; review ran after docs (stale counts); commit attribution; worktree memory and port limits.
  - **Also:** T-05 and T-08 start earlier, T-17 is registered, and docs moved after review.

## Execution summary

Recorded 2026-12-19.

| Stage | Outcome |
|---|---|
| 0 | Baseline `1af1bc7`; the plan landed as `9753e0a` |
| 1 | T-01 with every §4 contract (`d3bead7`) |
| 2 | T-02, T-03, T-04 → T-05, T-08 and FE T-11 + T-12, run as parallel worktree agents. Each was cherry-picked onto `main`, verified and pushed |
| 3 | T-06 pipeline |
| 4 | T-07 (M1), T-09, T-10 and T-17 |
| 5 | T-13: the container system check passed with no key (TASKS T-13 Notes); CI is green |
| 6 | Code review (Standards + Spec + an independent reviewer). All findings were fixed on 4 parallel fix branches (`c375bcf` … `f35cd2b`) |
| 7 | T-16 keyless docs (the `docs:` commits after `f35cd2b`) |

- **Totals:** about 40 commits on `main`, all pushed. 307 backend tests and 24 frontend tests. Mock eval
  1.00 on all three samples (hand-written fixtures).
- **Deviations from this plan:**
  - The §4 `ai.RenderedPrompt` contract was removed in review: `PromptBuilder.build` returns `AiRequest`.
  - The `EnvReader` seam was replaced by a `@Value` key-presence check.
  - CI raised `--min-score` to 1.0 before T-14 (§5 said it would stay at 0), because the T-17 fixtures
    already score 1.0 and a threshold of 0 could never fail.
- **Remains:**
  - T-14: live runs, recorded fixtures, `samples/expected/`, live metrics.
  - T-15: E1–E3.
  - The live parts of T-16.
  - All three need an API key, about $1–3 in total.
