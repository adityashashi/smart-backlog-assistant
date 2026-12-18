---
name: next-task
description: Find the first unticked task in docs/TASKS.md whose dependencies are all ticked, and print its brief.
disable-model-invocation: true
allowed-tools: Read, Grep, Bash(git status*), Bash(git log*)
---

# Next task

Read-only. Change nothing.

## Steps

1. Read `docs/TASKS.md`. For every `## T-xx` heading record: id, title, whether its `- [ ] Status` /
   `- [x] Status` box is ticked, and its **Depends on** ids.
2. Pick the first unticked task, in file order, whose dependencies are all ticked. That one is **next**.
3. Run `git status --porcelain` and `git log -1 --oneline`. Uncommitted changes may be an unfinished task; say so.

**Done when:** you have named the next task, or shown that every unticked task is blocked, with its blockers.

## Output

```
NEXT: T-xx <title>
Depends on: T-aa ✓, T-bb ✓
SDD: §n, §m · Req: FR-nn, NFR-nn
Acceptance criteria (verbatim):
- ...
Likely reviewers: <from the root CLAUDE.md table, by the paths in the task's Files list>
Milestone: <M1-M4 if this task completes one>
Unblocked after it: T-yy, ...
Working tree: clean | <n> uncommitted paths (<what they look like>)
Start with: /implement-task T-xx
```

When nothing is unblocked, list each unticked task with its unticked dependencies instead.
