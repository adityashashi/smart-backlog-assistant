#!/usr/bin/env bash
# PostToolUse (Edit|MultiEdit|Write): lint the edited file and feed errors back to Claude.
#   frontend/**/*.ts(x): oxlint on that file. Exit 2 with its output when it reports errors.
#   backend/**/*.java:   nothing, on purpose. The dev machine has no JDK, so a Java check means a Docker Maven
#                        run (~5-15 s) per edit, which would make every multi-file change crawl. stop-verify.sh
#                        runs spotless:apply + compile once before Claude finishes instead.
# Skips silently when node_modules is not installed yet.
set -euo pipefail

INPUT="$(cat)"
ROOT="${CLAUDE_PROJECT_DIR:-$(pwd)}"
command -v jq >/dev/null 2>&1 || exit 0
FILE="$(printf '%s' "$INPUT" | jq -r '.tool_input.file_path // empty' 2>/dev/null || true)"
[[ -n "$FILE" && -f "$FILE" ]] || exit 0

case "$FILE" in
  */node_modules/* | */dist/*) exit 0 ;;
  "$ROOT"/frontend/*.ts | "$ROOT"/frontend/*.tsx | frontend/*.ts | frontend/*.tsx) ;;
  *) exit 0 ;;
esac

OXLINT="$ROOT/frontend/node_modules/.bin/oxlint"
[[ -x "$OXLINT" ]] || exit 0

cd "$ROOT/frontend" # oxlint reads .oxlintrc.json from the working directory
if ! out="$("$OXLINT" "$FILE" 2>&1)"; then
  printf 'oxlint errors in %s (fix them):\n%s\n' "$FILE" "$out" | head -c 6000 >&2
  exit 2
fi
exit 0
