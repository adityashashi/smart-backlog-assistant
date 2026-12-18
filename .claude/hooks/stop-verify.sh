#!/usr/bin/env bash
# Stop hook: before Claude finishes, check the areas that have uncommitted changes.
#   backend Java/pom changed -> scripts/mvn.sh -B -q spotless:apply compile   (formats, then compiles)
#   frontend TS changed      -> npm run typecheck
# Exit 2 with the errors on stderr keeps Claude working; exit 1 reports a tooling problem (Docker down,
# node_modules missing) to the user without looping Claude; exit 0 lets it stop.
# Loop guard: when stop_hook_active is true, Claude is already continuing because of this hook -> allow stop.
# Skip cache: a fingerprint of the changed files is stored after a clean run, so turns that change nothing
# (questions, reviews) do not pay for another Docker build. Tests are not run here; the verify skill does that.
set -euo pipefail

INPUT="$(cat)"
ROOT="${CLAUDE_PROJECT_DIR:-$(pwd)}"
cd "$ROOT"

active="$(printf '%s' "$INPUT" | jq -r '.stop_hook_active // false' 2>/dev/null || echo false)"
[[ "$active" == "true" ]] && exit 0
git rev-parse --is-inside-work-tree >/dev/null 2>&1 || exit 0

CACHE_DIR="${TMPDIR:-/tmp}/sba-stop-verify-$(printf '%s' "$ROOT" | shasum | cut -c1-12)"
mkdir -p "$CACHE_DIR"

# Uncommitted (modified, added or untracked) paths matching an extended regex.
changed() { git status --porcelain --untracked-files=all 2>/dev/null | cut -c4- | grep -E "$1" || true; }
fingerprint() { # $1 = newline-separated paths; content hash so an edit after a clean run counts as new
  printf '%s\n' "$1" | while IFS= read -r f; do [[ -f "$f" ]] && shasum "$f" || echo "deleted $f"; done | shasum | cut -c1-40
}
fresh() { [[ "$(cat "$CACHE_DIR/$1" 2>/dev/null || true)" != "$2" ]]; }

failures=""

java_files="$(changed '^backend/(src/.*\.java|pom\.xml)$')"
if [[ -n "$java_files" ]]; then
  fp="$(fingerprint "$java_files")"
  if fresh backend "$fp"; then
    if out="$(scripts/mvn.sh -B -q spotless:apply compile 2>&1)"; then
      # spotless:apply may have reformatted files; store the post-format fingerprint.
      fingerprint "$(changed '^backend/(src/.*\.java|pom\.xml)$')" >"$CACHE_DIR/backend"
    elif printf '%s' "$out" | grep -q '\[ERROR\]'; then
      failures+="scripts/mvn.sh -B -q spotless:apply compile failed:
$(printf '%s\n' "$out" | grep -E '\[ERROR\]' | sed "s#/w/#$ROOT/#g" | head -40)
"
    else
      printf 'stop-verify: the backend check could not run (tooling problem, e.g. Docker not running):\n%s\n' \
        "$(printf '%s\n' "$out" | tail -n 5)" >&2
      exit 1
    fi
  fi
fi

ts_files="$(changed '^frontend/(src/.*\.tsx?|[^/]*\.ts|tsconfig[^/]*\.json)$')"
if [[ -n "$ts_files" && -d frontend/node_modules ]]; then
  fp="$(fingerprint "$ts_files")"
  if fresh frontend "$fp"; then
    if out="$(cd frontend && npm run -s typecheck 2>&1)"; then
      printf '%s' "$fp" >"$CACHE_DIR/frontend"
    elif printf '%s' "$out" | grep -qE 'error TS[0-9]+'; then
      failures+="npm run typecheck failed:
$(printf '%s\n' "$out" | grep -E 'error TS' | head -40)
"
    else
      printf 'stop-verify: typecheck could not run (tooling problem):\n%s\n' "$(printf '%s\n' "$out" | tail -n 5)" >&2
      exit 1
    fi
  fi
fi

if [[ -n "$failures" ]]; then
  printf 'Stop blocked by .claude/hooks/stop-verify.sh. Fix these before finishing (or tell the user why you cannot):\n%s' \
    "$failures" | head -c 8000 >&2
  exit 2
fi
exit 0
