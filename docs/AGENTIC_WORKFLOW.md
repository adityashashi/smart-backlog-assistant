# Agentic workflow: how Claude Code builds this repo

The brief asks to "show how AI was used in your development process". This repo was specified with AI help
(`docs/research/`, `docs/SDD.md`, `docs/TASKS.md`) and is implemented by Claude Code sessions, one task at a time,
against that spec. This document describes the steering layer that keeps those sessions on the spec, makes them
prove their claims, and records what happened. It is written for the reviewers as much as for the agents.

The design rule: **a promise the product makes is enforced by something that runs, not only by something written
down.** Instructions (CLAUDE.md, rules) explain the promise; tests, hooks and reviewer agents check it.

## Layers

| Layer | Files | What it carries | Loaded |
|---|---|---|---|
| Root memory | `CLAUDE.md` | Product promise, commands, spec map, 10 invariants, the task loop, reviewer table, definition of done | Every session |
| Package memory | `backend/CLAUDE.md`, `frontend/CLAUDE.md` | Package rules (SDD §3.3), Spring Boot 4 and React 19 specifics, test conventions | When working in that directory |
| Path rules | `.claude/rules/ai-and-prompts.md`, `backend-java.md`, `frontend.md` | The concrete "how" of the invariants, right where mistakes happen (the Claude request shape, prompt immutability, annotate-not-mutate validation) | When a matching file is read or edited |
| Skills | `.claude/skills/*/SKILL.md` | Procedures with explicit completion criteria: the task loop, verification, eval, prompt iteration, AI logging | On demand |
| Agents | `.claude/agents/*.md` | Independent, read-only review of each diff, plus a red-test writer | Launched per task |
| Hooks | `.claude/hooks/*.sh` via `.claude/settings.json` | Deterministic guards: secrets, force pushes, lint, compile/typecheck before finishing | Every tool call / stop |
| Permissions | `.claude/settings.json` | Routine build and git commands run unprompted; anything else gets Claude Code's default prompt; `.env` files and `curl … \| sh` are denied | Always |
| CI | `.github/workflows/ci.yml` | Build, tests, mock eval and Docker build on every push, independent of Claude Code | On push |

The spec chain the layers point at: `docs/BRIEF.md` → `docs/research/` → `docs/research/00-decisions.md` (binding)
→ `docs/REQUIREMENTS.md` (what) → `docs/SDD.md` (how) → `docs/TASKS.md` (order).

### Why the Maven helper matters

The development machine has no JDK (D-08). `scripts/mvn.sh` runs `./mvnw` locally when a JDK 25+ actually works,
and otherwise inside `maven:3.10.3-eclipse-temurin-25` with a cached `sba-m2` volume. Every instruction, hook and
skill calls it, so an agent never needs to know which path it is on. (macOS ships a `/usr/bin/java` stub that
exists but cannot run, so the helper checks `java -version`, not `command -v java`.) The Docker path forwards no
environment, so Maven-driven runs are always keyless and land in mock mode.

## The per-task loop

```mermaid
flowchart TD
  start(["/implement-task T-xx"]) --> claim["1 Claim: box unticked, deps ticked, tree clean"]
  claim --> read["2 Read task + cited SDD sections + package CLAUDE.md"]
  read --> gap{"SDD silent or wrong?"}
  gap -- yes --> ask["Stop and ask the user;<br/>update the SDD in the same commit"] --> read
  gap -- no --> plan["3 Plan: criterion → test → files"]
  plan --> red["4 Red tests (test-writer agent)<br/>watched failing for the right reason"]
  red --> green["5 Green: smallest change + why-comments"]
  green --> stuck{"Two failed attempts?"}
  stuck -- yes --> stop(["Stop, report what was tried"])
  stuck -- no --> verify["6 verify skill: scripts/mvn.sh -B verify, npm lint/typecheck/test/build<br/>+ run-eval (mock) when ai/prompts/validation changed"]
  verify --> review["7 Reviewers in parallel"]
  review --> high{"Open HIGH?"}
  high -- yes --> green
  high -- no --> record["8 log-ai-usage → docs/AI_LOG.md; tick boxes in TASKS.md"]
  record --> commit(["9 Commit 'T-xx: summary', push (never force), /clear"])
```

Hooks run throughout: `guard-paths` before every tool call, `post-edit` after every edit, `stop-verify` whenever
the agent tries to finish.

- **One task per session, then `/clear`.** A fresh context per task keeps earlier details from leaking into
  decisions and keeps the always-loaded instructions sharp.
- **Evidence over claims.** "Done" means command output in the transcript. The `verify` skill reports exit codes;
  a check that did not run is reported as NOT RUN, never as passing.
- **Stop-and-ask.** When the SDD is silent or wrong, the agent quotes it, offers options and waits. The user's
  decision lands in the SDD in the same commit as the code, so spec and code never drift apart.
- **One commit per task**, subject `T-xx: summary`. Commit attribution is set to empty in `.claude/settings.json`
  (the user's choice, `26e04c8`), so commits carry no tool trailer; AI involvement is documented in
  [AI_LOG.md](AI_LOG.md) instead. In the parallel phase, the orchestrator merged worker branches by cherry-pick
  and pushed after each merge ([IMPLEMENTATION_PLAN](IMPLEMENTATION_PLAN.md#execution-summary)).

## Reviewers: which runs when

| Agent | Model | Runs when the diff touches | Checks | Returns |
|---|---|---|---|---|
| `spec-compliance-reviewer` | sonnet | anything, before a task is ticked | Each acceptance criterion has code and a test that asserts it; names, slugs, defaults match the SDD; no unscoped changes | COMPLETE/INCOMPLETE, criterion table with `file:line` |
| `ai-integration-reviewer` | opus | `ai/`, `config/AiConfig`, `prompts/`, `validation/`, `pipeline/`, log lines | SDK identifiers only from research 01; request shape per SDD §7.3 / D-13; stop-reason and exception mapping §7.4; prompt versioning §8; grounding §9; content-free logs §11 | PASS/FAIL, findings with quoted code and fix |
| `code-quality-reviewer` | sonnet | production Java or TypeScript | Readability, why-comments, error handling, dead code, over-engineering, LOC budget via `scripts/loc.sh` vs SDD §16 | PASS/FAIL, LOC table, findings |
| `test-writer` | inherits | start of a task with several criteria | Writes red JUnit/WireMock/MockMvc or Vitest/RTL tests from the criteria | Criterion → test → quoted red output |

Reviewers are read-only (no Edit/Write tools). Every finding must cite `file:line` and quote code; anything
unanchored goes under "Questions", which keeps confident but unfounded findings out of the fix list.

## Skills

| Skill | Invoked by | Does |
|---|---|---|
| `/implement-task T-xx` | user | The loop above, each step ending on a completion criterion |
| `/next-task` | user | First unticked task whose dependencies are ticked, with its brief |
| `verify` | agent or user | Maven verify, frontend lint/typecheck/tests/build, mock eval when relevant; exit codes quoted |
| `run-eval` | agent or user | `--eval` in mock mode, or live after a cost estimate and the user's yes; appends a row to `docs/TESTING.md` |
| `prompt-iteration` | agent or user | New `system-vN+1.txt`, live eval before and after, an iteration-log row in `docs/PROMPTS.md` |
| `log-ai-usage` | agent or user | Appends an evidence-backed entry to `docs/AI_LOG.md` |

The two that start work are user-invoked (`disable-model-invocation: true`), so a human decides when a task begins.
The rest are model-invocable, so the agent reaches them at the right moment (before claiming done, after a prompt
change, when corrected).

## Hooks

| Event | Script | Behaviour | Exit codes |
|---|---|---|---|
| SessionStart | `session-start.sh` | Prints the next unticked task with its dependencies, and the git status | always 0 |
| PreToolUse (Read, Edit, MultiEdit, Write, NotebookEdit, Bash) | `guard-paths.sh` | Blocks `.env`/`.env.*` by path or command token (`.env.example` allowed), `sk-ant-…` keys in writes or commands, `curl`/`wget` piped to a shell, and force pushes (`-f`, `--force`, `--force-with-lease`); plain pushes pass (the user authorised them, `1f7d332`) | 2 = blocked, reason to Claude |
| PostToolUse (Edit, MultiEdit, Write) | `post-edit.sh` | oxlint on each edited frontend `.ts`/`.tsx`; errors go back to Claude. Java is skipped on purpose: a Docker Maven run per edit is too slow, so the stop hook covers it once | 2 = lint errors |
| Stop | `stop-verify.sh` | Java changed → `scripts/mvn.sh -B -q spotless:apply compile`; frontend changed → `npm run typecheck`. A fingerprint cache skips turns that changed nothing; `stop_hook_active` prevents loops | 2 = errors, keep working; 1 = tooling problem shown to the user |

Self-test (`exit=2` = blocked, `exit=0` = allowed). Run `.env` cases from a JSON file: inside Claude Code the
guard also inspects the test command itself and blocks any line naming `.env`.

```bash
echo '{"tool_name":"Bash","tool_input":{"command":"git push --force origin main"}}' | .claude/hooks/guard-paths.sh; echo "exit=$?"  # exit=2
echo '{"tool_name":"Bash","tool_input":{"command":"git commit -m \"push fix\""}}' | .claude/hooks/guard-paths.sh; echo "exit=$?" # exit=0
echo '{"tool_name":"Read","tool_input":{"file_path":".env.example"}}' | .claude/hooks/guard-paths.sh; echo "exit=$?"           # exit=0
echo '{"stop_hook_active":true}' | .claude/hooks/stop-verify.sh; echo "exit=$?"                                                 # exit=0
```

## Permissions

- **allow:** `scripts/mvn.sh`, `scripts/loc.sh`, `scripts/run-cli.sh`, `scripts/run-samples.sh`,
  `APP_AI_MODE=mock scripts/*`, `npm run`/`npm test`, `npx oxlint`, `docker compose`, read-only git, `git add`,
  `git commit`.
- **ask:** no explicit rules (dropped in `26e04c8`). Anything not allowed, including a paid `APP_AI_MODE=live` run
  and `git push`, gets Claude Code's default permission prompt. Force pushes are blocked by the guard hook.
- **deny:** Read/Edit/Write of `.env`, `.env.local` and similar; `curl|wget … | sh|bash`.
- Denies name `.env` variants explicitly because deny beats allow: a `.env.*` deny would also hide
  `.env.example`. The guard hook covers every other `.env.*` name and catches rewrites such as `cat ./.env`
  that a prefix rule misses. Personal overrides go in `.claude/settings.local.json` (git-ignored).

## How AI usage is recorded

| Record | What goes in | Written by |
|---|---|---|
| `docs/AI_LOG.md` | One entry per task session, plus every correction and every AI mistake caught by a test, hook, reviewer or eval, each with quoted evidence and the prevention added | `log-ai-usage` skill |
| `docs/PROMPTS.md` | Product prompt versions, technique rationale, and an iteration log with before/after eval numbers | `prompt-iteration` skill |
| `docs/TESTING.md` | Every eval run (mock and live): scores per sample, quotes verified, cost | `run-eval` skill |
| `docs/TASKS.md` Notes | Out-of-scope findings and manual-check evidence per task | `implement-task` |
| git history | One `T-xx:` commit per task with the verification commands in the body | `implement-task` |
| `docs/research/` | The AI-assisted research and decisions behind the spec | Spec phase |

Nothing in these files is written from memory: each entry quotes a command output, a reviewer finding, a hook
message or the user's words.

## Checking the setup

Inside Claude Code: `/memory` (loaded CLAUDE.md files), `/hooks`, `/agents`, `/context`. Outside: the hook
self-test above, and `scripts/mvn.sh -B -q verify`.
