---
name: run-eval
description: Run the rubric eval (--eval) over the three samples, in mock mode by default or live after a cost warning and the user's yes, and record the scores in docs/TESTING.md. Use after changing ai/, prompts, validation, eval or samples, or when asked how good the output is.
---

# Run eval

The eval scores each sample's result against `samples/rubrics/sample-N.json` (SDD §5.5, §14.3). Mock mode replays
canned responses (hand-written for the samples until T-14 records live ones): free, deterministic, and the CI gate. Live mode re-runs Claude: the real measurement, and paid.
Needs T-10 (eval harness); before that, report NOT RUN.

## 1. Pick the mode

- **Mock** (default). Runs the current source through Maven, so no image rebuild is needed, and the Docker path
  forwards no key:
  ```bash
  (set -o pipefail; scripts/mvn.sh -B -q spring-boot:run \
    -Dspring-boot.run.arguments="--eval --min-score=0 --out=../out/eval" 2>&1 | tail -n 40); echo "exit=$?"
  ```
  Until T-14 records fixtures, every sample gets `generic.json` and scores low; that is expected.
- **Live**, only when the task or the user asks for it. First tell the user, in one message: the number of calls
  (one per sample, 3), the estimated cost (~$0.15 per call at SDD §7.6 prices, so ~$0.50), that it needs
  `ANTHROPIC_API_KEY` in their shell or `.env`, and the command. Wait for an explicit yes. Then:
  ```bash
  (set -o pipefail; APP_AI_MODE=live scripts/run-cli.sh --eval --min-score=0 --out=out/eval-live 2>&1 | tail -n 40); echo "exit=$?"
  ```
  `scripts/run-cli.sh` rebuilds the image first (`docker compose run --build`), so it runs the current source.
  A missing key fails startup with `APP_AI_MODE=live requires ANTHROPIC_API_KEY`: ask the user to set it.

**Done when:** the command ran and you have its exit code and the score table from stdout.

## 2. Read the result

From stdout and `out/eval*/eval-report.json`, take per sample: mode, required passed/total, advisory, score,
quotes verified, validation status, and every failed required check with its `detail`. Live: also tokens,
latency and the total estimated cost.

Compare with the newest earlier row in `docs/TESTING.md` → Results → Eval for the same mode and prompt. A required
check that went pass → fail is a regression; name it.

## 3. Record in `docs/TESTING.md`

Under **Results**:

- **Eval** table: one row per sample (Mode, Prompt, Required passed, Advisory, Score, Quotes verified,
  Validation), with Notes = `<date> <git rev-parse --short HEAD>[+dirty], effort <x>, <report path>`. Replace the
  row that still says `pending` for the same sample, mode and prompt; otherwise append, so earlier runs stay visible.
- **Live run metrics** (live only): model served, stop reason, tokens, latencies and estimated cost per sample.
- Keep the evidence: `out/` is git-ignored, so copy each live run's `eval-report.md` to
  `samples/expected/eval-report-<mode>-<prompt>[-<label>].md` and link it in Notes. T-14's canonical live report
  is `samples/expected/eval-report-live.md`.

Rubrics and fixtures stay as they are while you investigate a failure. A check that looks wrong goes to the user;
editing a rubric to turn a run green hides a real result.

**Done when:** the rows are in `docs/TESTING.md` with numbers copied from this run's output.

## Report

```
Mode: mock | live    Exit: <code>    Prompt: vN    Cost: $x.xx (live)
| Sample | Required | Score | Quotes verified | Validation | vs previous |
Failed required checks: <id: detail>
Regressions: <check ids pass→fail, or none>
Recorded: docs/TESTING.md Results rows (<date>), report <path>
```
