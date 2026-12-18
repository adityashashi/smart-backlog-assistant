# Prompts

A prompt version is the pair `system-vN.txt` + `user-vN.txt` (`system-v1.txt` + `user-v1.txt`, ...), per SDD §8.4.
An unchanged user template is still copied into the new version's file, so every version is self-contained.
`system-v0.txt` + `user-v0.txt` are the ablation control (SDD §8.4), never the default.

- The active version is selected by `app.ai.prompt-version` in `application.yml` (env `APP_AI_PROMPT_VERSION`).
- The version id is echoed in every analysis result as `meta.promptVersion`, so outputs can be traced to the prompt that produced them.
- Never edit a released version in place: copy both files to the next `vN` (the `prompt-iteration` skill) and log the
  change in `docs/PROMPTS.md` per SDD §8.4: motivation, diff summary, and before/after eval scores from real runs.
