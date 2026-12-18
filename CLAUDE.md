# Smart Backlog Assistant

A take-home submission (brief: `docs/BRIEF.md`). One source document (`.md`, `.txt`, `.pdf`) plus an optional
backlog JSON goes in; a reviewable backlog increment comes out: key requirements, each with a verbatim source
quote, then INVEST user stories with Given/When/Then criteria, MoSCoW priority, category and size, plus
duplicates, conflicts, gaps and open questions. One Claude call per run; code then checks the output.

The core promise: **every story is grounded** in a quote from the source, the tool **raises open questions
instead of inventing requirements**, and it **runs without an API key** (mock mode serves canned responses: hand-written for the three samples until T-14 records live ones).

## Commands

The dev machine has no JDK. Every Maven call goes through `scripts/mvn.sh`, which runs `./mvnw` locally when a
JDK 25+ works and in Docker otherwise (cached `sba-m2` volume). Run it from any directory.

- Backend: `scripts/mvn.sh -B -q verify` (build + all tests), `scripts/mvn.sh -B test -Dtest=QuoteMatcherTest`
  (one class), `scripts/mvn.sh -B -q spotless:apply` (format; CI runs `spotless:check`).
- Frontend (`cd frontend`): `npm run lint` (oxlint), `npm run typecheck`, `npm test -- --run`, `npm run build`, `npm run dev`.
- CLI: `APP_AI_MODE=mock scripts/run-cli.sh --input=samples/inputs/01-pocketly-sprint-planning.md --backlog=samples/backlogs/01-pocketly.backlog.json --out=out/sample-1`.
- Eval: `APP_AI_MODE=mock scripts/run-cli.sh --eval` (default `--min-score` 1.0, as in CI; use the `run-eval` skill).
- Full app: `docker compose up --build`, then http://localhost:8080. LOC count: `scripts/loc.sh`.

`scripts/run-cli.sh` goes through Docker Compose, which forwards `ANTHROPIC_API_KEY` from the shell or `.env`.
Prefix every CLI or eval run with `APP_AI_MODE=mock`. A live run costs money: only with the user's go-ahead.

## Spec: read before you code

The spec is the source of truth; code that disagrees with it is a bug.

- `docs/TASKS.md`: the task queue: id, dependencies, SDD sections, files, acceptance criteria.
- `docs/SDD.md`, cited "SDD §n": §3 components + package rules, §4 domain model/schema/limits, §5 REST, errors,
  CLI, eval contract, §6 input, §7 AI integration, §8 prompts, §9 validation, §10 rendering, §11 logging,
  §12 frontend, §13 config, §14 testing + eval, §15 packaging/CI, §16 LOC budget, §17 risks/unverified.
- `docs/REQUIREMENTS.md` (FR/NFR ids, brief-compliance matrix) and `docs/research/00-decisions.md` (D-01…D-21,
  binding; a decision beats the SDD). `docs/research/01-anthropic-java-sdk.md` is the only source of SDK identifiers.

When the SDD is silent, ambiguous or wrong for what the task needs, stop and ask the user. Once they decide,
update the SDD (and `00-decisions.md` if a decision changes) in the same commit as the code.

## Invariants

The product's promises, enforced by tests, hooks and reviewers. Each is a hard guardrail.

1. **Documents are untrusted data.** Source text and backlogs travel id-tagged in the user message (SDD §8.2,
   single-pass templating) under the system prompt's untrusted-content policy. The model gets no tools.
2. **Grounded output, annotated not mutated.** Every key requirement carries a `sourceQuote`; every story cites
   requirement ids. `ResultValidator` flags problems in `validation` and returns the model's `result` exactly
   as deserialized (SDD §1.4, §9).
3. **Content-free logs.** Log ids, counts, sizes, durations, tokens and slugs (SDD §11.1). Document, backlog,
   prompt and model-output text, `AnthropicInvalidDataException` messages and keys stay out of every log line.
4. **The request shape is fixed by config and SDD §7.3.** Model id, effort, max tokens, prompt version and
   prices come from `AppProperties`. The Opus 5.5 request carries no `thinking`, temperature/top_p/top_k,
   prefill, tools or `tool_choice`.
5. **Reject, never truncate.** Inputs over the SDD §4.4 limits fail with 413 `input-too-large` naming both numbers.
6. **Mock mode always runs.** With no key, the app, CLI, eval and every automated test work offline (SDD §7.5,
   §14). Tests pin `app.ai.mode=mock` or build clients against WireMock.
7. **Prompts are versioned.** Released `prompts/system-vN.txt` / `user-vN.txt` files are immutable; a change is a
   new `vN+1` plus a `docs/PROMPTS.md` iteration-log row with measured numbers (`prompt-iteration` skill).
8. **Simple beats complete.** Core logic targets ~500 LOC (D-10, SDD §16; check with `scripts/loc.sh`). Build
   what the task asks and nothing beyond it.
9. **Comments say why.** The brief grades "comments explaining key decisions": put a one-line *why* at each
   decision point (schema order for grounding, no prefill, local PDF extraction, annotate-not-mutate, single-pass
   templating, a status-code choice). Leave the *what* to the code.
10. **Secrets live in the environment.** `.env` is off-limits to agents (guard hook); `.env.example` holds names.

## Workflow: one task per session

Run tasks with `/implement-task T-xx` (or find one with `/next-task`). When the user asks for a task some other
way, follow `.claude/skills/implement-task/SKILL.md` anyway. The loop:

**read task + SDD sections → plan → red test → implement → verify (real output) → reviewers → AI log → tick the box + commit `T-xx: summary`.**

- One task id per session, one commit per task. Plain `git push` is allowed (the user authorised it); force pushes are blocked. Findings outside the task go into that task's
  **Notes** in `docs/TASKS.md`, unfixed.
- Evidence: a claim that something passes carries the command and its output in your reply.
- After two failed attempts at the same fix, stop and tell the user what you tried.

### Reviewers (`.claude/agents/`)

| The diff touches | Run |
|---|---|
| anything (always, before ticking) | `spec-compliance-reviewer` |
| `ai/`, `config/AiConfig`, `prompts/`, `validation/`, `pipeline/`, log lines | `ai-integration-reviewer` (+ `run-eval` skill when prompts, validation or eval change) |
| production code (Java or TS) | `code-quality-reviewer` |

`test-writer` writes the red tests when a task needs more than a couple.

## Definition of done

- Every acceptance criterion maps to a test you watched go red, then green, in this session (manual criteria:
  command + output recorded in the task's Notes).
- `scripts/mvn.sh -B verify` exits 0. When frontend files changed: `npm run lint`, `npm run typecheck`,
  `npm test -- --run`, `npm run build` exit 0. When `ai/`, prompts, validation or eval changed: the mock eval
  shows no regression.
- Reviewers report no open HIGH; each MEDIUM is fixed or named to the user.
- Any user-approved SDD change is in the same commit; the task box and its criteria are ticked.
- `docs/AI_LOG.md` has this session's entry (`log-ai-usage` skill).

## AI usage log

The brief grades "show how AI was used in your development process". `docs/AI_LOG.md` is that evidence. Append
through the `log-ai-usage` skill: one entry per task session, plus one whenever the user corrects you or a
test, hook, reviewer or eval catches an AI mistake. Every entry quotes something that happened.

## Hooks

- `guard-paths`: blocks `.env*` access (not `.env.example`), `sk-ant-` secrets in writes or commands,
  `curl | sh` and force pushes (`git push -f/--force/--force-with-lease`).
- `post-edit`: runs oxlint on each edited frontend `.ts`/`.tsx` file and feeds errors back. Java is not checked
  per edit (a Docker build per edit is too slow); `stop-verify` covers it.
- `stop-verify`: before you finish, runs `spotless:apply compile` when Java changed and `npm run typecheck` when
  frontend changed, and keeps you working on errors.
- `session-start`: prints the next unchecked task and the git status.

When a hook blocks you, fix the cause; routing the same action through another tool works around the hook.

## More context

- Package conventions: `backend/CLAUDE.md`, `frontend/CLAUDE.md`. Path rules in `.claude/rules/` load with
  matching files (AI and prompts, Java, frontend).
- How the steering fits together: `docs/AGENTIC_WORKFLOW.md`. Other docs: `README.md`, `docs/ARCHITECTURE.md`,
  `docs/DATAFLOW.md`, `docs/PROMPTS.md`, `docs/TESTING.md`, `docs/REFLECTION.md`.
