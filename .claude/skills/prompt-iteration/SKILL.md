---
name: prompt-iteration
description: Change the product prompt the versioned way - create prompts/system-vN+1.txt (and user-vN+1.txt), run the eval before and after, and append a docs/PROMPTS.md iteration-log row with real numbers. Use whenever system or user prompt text would change, including the SDD §8.5 experiments in T-15.
---

# Prompt iteration

Released prompt files are immutable (SDD §8.4): `meta.promptVersion` in every recorded result names the exact text
that produced it, so editing `system-v1.txt` in place would make old results lie. Every change is a new version
with measured before/after numbers. Spec: SDD §8.3–§8.5; rules: `.claude/rules/ai-and-prompts.md`.

## Steps

1. **Motivation.** Name the evidence for the change: a failed rubric check id with its `detail`, a validation
   warning count, or an SDD §8.5 experiment id (E1–E3). Without evidence, stop and ask the user.
2. **Baseline.** Note the current default `app.ai.prompt-version` and its newest eval row in `docs/TESTING.md`. A
   prompt change only shows up in **live** runs (mock replays recorded output), so a baseline needs a live run of
   the current version; reuse the newest live row when nothing else changed since.
3. **New version.** Copy `backend/src/main/resources/prompts/system-vN.txt` → `system-vN+1.txt` and
   `user-vN.txt` → `user-vN+1.txt` (an unchanged user template is still copied: each version is self-contained).
   Change only the rule the motivation points at. Leave the released files untouched.
4. **Test pin.** Extend `PromptBuilderTest` so the new version loads and contains the changed rule; run
   `scripts/mvn.sh -B test -Dtest=PromptBuilderTest`.
5. **After run.** Invoke `run-eval` in live mode with `--app.ai.prompt-version=vN+1` appended to the CLI args
   (Spring binds `--name=value` args as properties and they beat the `APP_AI_PROMPT_VERSION` that
   `docker-compose.yml` forwards, so the run uses exactly the version named).
   E2 sets effort the same way (`--app.ai.effort=low`). Use a distinct `--out` per run, and keep both reports.
6. **Log.** In the `## Iteration log` table of `docs/PROMPTS.md`
   (`| Version | Date | Change | Hypothesis | Measured effect on eval | Evidence |`), add the new version's row or
   fill the matching `planned` experiment row (E1–E3). "Measured effect" gives before → after per sample, copied
   from the two eval outputs, plus cost; "Evidence" links both saved reports under `samples/expected/` (`run-eval`
   step 3). An experiment not yet run stays `planned`, never given numbers.
7. **Adopt or not.** Adopting `vN+1` as the default needs the user's yes; then update `app.ai.prompt-version` in
   `application.yml`, SDD §8 (and §13 default), re-record the mock fixtures (T-14 procedure), and confirm the mock
   eval is green, all in one commit. Not adopted: keep the files and the row; the result is evidence either way.
8. Invoke `log-ai-usage` with kind **Prompt / iteration**, linking the PROMPTS.md row.

**Done when:** `system-vN+1.txt` exists, the released files are unchanged (`git diff --stat` shows only new
prompt files), and PROMPTS.md has a row whose numbers trace to two eval runs from this session (or earlier rows
it cites).
