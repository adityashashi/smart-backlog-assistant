---
name: verify
description: Run this repo's checks (Maven verify, frontend lint/typecheck/tests/build) and report real command output with exit codes. Use before claiming a task, fix or change is done, or when asked whether the build or tests pass.
---

# Verify

Evidence, not belief: a check passes only when you ran it in this session and its exit code was 0.

## Steps

1. See what changed: `git status --porcelain` and `git diff HEAD --stat` (before the first commit, `git status` only).
2. **Backend**, always when anything under `backend/` or `samples/` changed (samples feed tests), from the repo root:
   ```bash
   (set -o pipefail; scripts/mvn.sh -B verify 2>&1 | tail -n 40); echo "exit=$?"
   ```
   It runs in Docker when there is no JDK; paths in its output start with `/w/` (= the repo root). Quote the
   `Tests run: …, Failures: …, Errors: …` summary line. When formatting matters for CI, also run
   `scripts/mvn.sh -B -q spotless:check`.
3. **Frontend**, when anything under `frontend/` changed, one at a time from `frontend/`:
   ```bash
   (set -o pipefail; npm run lint 2>&1 | tail -n 20); echo "exit=$?"
   (set -o pipefail; npm run typecheck 2>&1 | tail -n 20); echo "exit=$?"
   (set -o pipefail; npm test -- --run 2>&1 | tail -n 30); echo "exit=$?"
   (set -o pipefail; npm run build 2>&1 | tail -n 10); echo "exit=$?"
   ```
4. **Mock eval**, when `ai/`, `prompts/`, `validation/`, `eval/` or `samples/` changed and T-10 is done: invoke
   the `run-eval` skill in mock mode.
5. On a failure, rerun that command without `tail` and find the first real error (`[ERROR]`, `FAILED`, `error TS`).

**Done when:** every check from steps 2–4 that applies has a recorded exit code, or an explicit NOT RUN with its
reason (for example: Docker daemon not running).

## Report

```
| Check | Exit | Result (quoted from output) |
| scripts/mvn.sh -B verify | 0 | "Tests run: 42, Failures: 0, Errors: 0, Skipped: 0" |
| npm run lint | 0 | "Found 0 warnings and 0 errors." |
| npm test -- --run | 1 | "Tests  2 failed | 14 passed" |
| run-eval (mock) | NOT RUN | T-10 not done yet |
First failure: <file:line + quoted error>
```

Mark PASS only on exit 0, quote result lines rather than summarizing, and never report NOT RUN as passing.
