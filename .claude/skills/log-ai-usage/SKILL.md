---
name: log-ai-usage
description: Append an evidence-backed entry to docs/AI_LOG.md, the graded record of how AI was used to build this repo. Use at the end of every task session, when the user corrects you, when a test, hook, reviewer or eval catches an AI mistake, and after a notable prompt or iteration.
---

# Log AI usage

The brief asks the submission to "show how AI was used in your development process" and to "document your AI
usage throughout (prompts, tools, iterations)". `docs/AI_LOG.md` is that record. Its value is that every entry
happened and points to proof.

## Entry kinds

- **Session**: one per task session: what the session did, which skills and agents ran, verification results.
- **Correction**: the user corrected the AI's work or plan.
- **Caught mistake**: a test, hook, reviewer or eval exposed something the AI got wrong.
- **Prompt / iteration**: a prompt that shaped the work, or a product-prompt iteration (the numbers live in
  `docs/PROMPTS.md`; this entry links them).

## Steps

1. **Check it is real.** You can quote the evidence: the user's words, a failing command's output, a reviewer
   finding with `file:line`, a hook's BLOCKED message, eval numbers. Without quotable evidence, log nothing.
2. **Read** `docs/AI_LOG.md` and use its **Entry template**: heading `### YYYY-MM-DD · T-xx: <summary>`, then
   the Tool / model, Prompt or task, What AI produced, What the human changed or rejected, and Evidence bullets.
3. **Append.**
   - **Session** and **Prompt / iteration** entries go above `## Entry template`, after the last entry (the
     `<!-- Append implementation entries below -->` marker shows where). Fill every bullet; "none" is a valid
     answer for what the human changed.
   - **Correction** and **Caught mistake** also get one row in the `## Mistakes caught` table: date, task, the
     mistake in one line, what caught it (user / test name / hook / reviewer finding / eval check id), and the fix.
     Replace the empty placeholder row the first time. Name any rule, test, hook or agent added to prevent a
     repeat, with its path, in the Fix cell.
   - Quote evidence trimmed to the lines that show the point. Leave out keys, env-file values and document or
     model text beyond a short quote.

**Done when:** the entry (and table row, for a mistake) is in place with every field filled, and you have told the
user its heading in one line.
