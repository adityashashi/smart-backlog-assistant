---
name: implement-task
description: Implement one task from docs/TASKS.md end to end - read, plan, red test, implement, verify, review, log, commit.
argument-hint: <task-id, e.g. T-04>
disable-model-invocation: true
---

# Implement task $0

One task, one session, one commit. Each step ends on a completion criterion: move on only when it holds, and
show the evidence in your reply.

## 1. Claim the task

- If `$0` is empty, ask the user for a task id and stop.
- Find `$0` in `docs/TASKS.md`. Stop and tell the user if its Status box is ticked, or if any **Depends on** task
  is unticked (name the blockers).
- Run `git rev-parse --verify HEAD`. If it fails (not a git repo, or no commit yet), stop and ask the user to
  make the initial baseline commit: the dirty-tree checks here, `git diff HEAD` in the reviewers and `verify`, and
  the stop hook all assume one. Never make that commit yourself.
- Run `git status --porcelain`. If the tree holds changes unrelated to `$0`, ask the user how to proceed.

**Done when:** a baseline commit exists, `$0` is unticked, its dependencies are ticked, and the tree is clean or
the user accepted its state.

## 2. Read

Read the task, every SDD section it cites, the REQUIREMENTS ids it names, `backend/CLAUDE.md` and/or
`frontend/CLAUDE.md`, and the existing code at the task's **Files** paths. Code that calls the Anthropic SDK
also needs `docs/research/01-anthropic-java-sdk.md` sections cited by SDD §7.

**Done when:** you can list the acceptance criteria verbatim and name the SDD sentence behind each one.

**Stop and ask** when the SDD is silent, ambiguous or wrong about something the task needs (a missing field, two
sections that disagree, an identifier that does not compile with no listed fallback). Quote the SDD text, give
the options, and wait. Once the user decides, edit the SDD (and `docs/research/00-decisions.md` if a D-xx changes)
in this task's commit.

## 3. Plan

Write a short plan in your reply: each criterion → the test that proves it → the files to change. Name the root
`CLAUDE.md` invariants the change touches. In plan mode, wait for approval.

**Done when:** every criterion has a planned test and every planned file traces to a criterion or the task's
**Files** list.

## 4. Red

Write the failing tests; hand them to the `test-writer` agent when there are more than a couple. Run the
narrowest command (`scripts/mvn.sh -B test -Dtest=<Class>`, `cd frontend && npm test -- --run <file>`).

**Done when:** every criterion has a test you watched fail for the right reason (an assertion, or a missing symbol
the task creates), with that output quoted.

## 5. Green

Write the smallest change that turns the tests green, with a one-line *why* comment at each key decision.
Out-of-scope findings go into the task's **Notes** in `docs/TASKS.md`, unfixed.

After two failed attempts at the same failure, stop: tell the user what you tried, what the output said, and
your best hypothesis. Suggest `/clear` with a sharper prompt.

**Done when:** the new tests pass, with output quoted.

## 6. Verify

Invoke the `verify` skill. When the diff touches `ai/`, prompts, `validation/` or `eval/`, also invoke `run-eval`
in mock mode and compare with the last recorded score in `docs/TESTING.md`. Run manual criteria now and paste
their command and output into the task's **Notes**.

**Done when:** every check `verify` requires for this diff exited 0 in this session, and the eval shows no
regression (when it applies).

## 7. Review

Launch the reviewers the root `CLAUDE.md` table selects for this diff, in parallel, always including
`spec-compliance-reviewer`. Pass each one `$0` and the diff range.

- Fix every HIGH. Fix each MEDIUM, or tell the user why it stays.
- After fixes, rerun `verify`, then rerun each reviewer that reported a HIGH (or quote the lines that resolve it).

**Done when:** no HIGH is open and `spec-compliance-reviewer` reports COMPLETE.

## 8. Record

- Invoke `log-ai-usage` for this session's entry, and once more for each AI mistake caught this session (user
  correction, a reviewer HIGH/MEDIUM on your code, a test, hook or eval exposing a wrong assumption).
- Tick `$0`'s Status box and each criterion in `docs/TASKS.md`.

**Done when:** `docs/AI_LOG.md` holds the new entries and the boxes are ticked.

## 9. Commit

Stage only this task's files by explicit path (`git add <paths>`), including `docs/TASKS.md`, `docs/AI_LOG.md`
and any approved SDD edit. Commit with subject `$0: <imperative summary>`; the body lists the criteria and the
verification commands that passed. Never push.

**Done when:** `git log -1 --stat` shows the commit and `git status` is clean, or the leftovers are named to the user.

## 10. Report

Reply with: files changed, each criterion with its test, the verification table, reviewer verdicts, AI_LOG entries
added, and Notes left for later tasks. Suggest `/clear` before the next task.
