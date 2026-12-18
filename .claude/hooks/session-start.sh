#!/usr/bin/env bash
# SessionStart: print a short orientation; stdout is added to Claude's context.
#   - the first task in docs/TASKS.md whose "- [ ] Status" box is unticked, with its dependencies
#     (a hint: /next-task checks that the dependencies are ticked)
#   - git branch, uncommitted path count, last commit
# Never fails the session: every failure degrades to a shorter message and exit 0.
set -euo pipefail
cat >/dev/null || true # consume hook input
ROOT="${CLAUDE_PROJECT_DIR:-$(pwd)}"
cd "$ROOT" 2>/dev/null || exit 0

echo "## Session orientation (.claude/hooks/session-start.sh)"

TASKS=docs/TASKS.md
if [[ -f "$TASKS" ]]; then
  # Task headings look like "## T-04: Prompt builder ..." followed by "- [ ] Status" / "- [x] Status".
  next="$(awk '/^## T-[0-9]+/ { h = $0; sub(/^## /, "", h) } /^- \[ \] Status/ && h != "" { print h; exit }' "$TASKS")"
  deps="$(awk -v h="## ${next}" '$0 == h { f = 1; next } f && /^\*\*Depends on:\*\*/ { sub(/^\*\*Depends on:\*\* */, ""); print; exit }' "$TASKS")"
  done_n="$(grep -c '^- \[[xX]\] Status' "$TASKS" || true)"
  open_n="$(grep -c '^- \[ \] Status' "$TASKS" || true)"
  echo "- Next unticked task: ${next:-none} (depends on: ${deps:-n/a}). Tasks: $done_n done, $open_n open."
fi

if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  branch="$(git branch --show-current 2>/dev/null || true)"
  changes="$(git status --porcelain 2>/dev/null | wc -l | tr -d ' ')"
  last="$(git log -1 --pretty='%h %s' 2>/dev/null || true)"
  echo "- git: branch ${branch:-?}, $changes uncommitted path(s), last commit: ${last:-none}"
  if [[ "$changes" != "0" ]]; then
    echo "- The tree is dirty: find out whether these changes belong to the current task before starting another."
  fi
fi
echo "- Start with /implement-task T-xx (or /next-task). Maven runs only through scripts/mvn.sh (no local JDK)."
exit 0
