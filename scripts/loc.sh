#!/usr/bin/env bash
# Count lines of code per D-10 and SDD §16: code lines only (cloc), excluding tests, build files,
# generated code and boilerplate (package-info.java, main.tsx, setupTests.ts, CSS, JSON, config files).
# Prompt text (backend/src/main/resources/prompts/*.txt) is not code: it is reported on its own line,
# never added to the code total. T-13 splits the code total into SDD §16's core and supporting tiers.
# Edit the lists below to change what counts; the README reports the result together with this method.
#
# Counted code paths (relative to the repo root):
CODE_PATHS=(
  backend/src/main/java/com/smartbacklog
  frontend/src
)
# Prompt text, reported separately:
PROMPT_DIR=backend/src/main/resources/prompts
# Excluded file patterns (find -name globs):
EXCLUDES=(
  package-info.java
  '*.test.ts'
  '*.test.tsx'
  setupTests.ts
  main.tsx
  vite-env.d.ts
  '*.css'
  '*.md'
  .gitkeep
)
# Counted code extensions:
EXTS=(java ts tsx)

set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

list_files() {
  local name_args=() excl_args=()
  for e in "${EXTS[@]}"; do name_args+=(-o -name "*.$e"); done
  for x in "${EXCLUDES[@]}"; do excl_args+=(! -name "$x"); done
  find "${CODE_PATHS[@]}" -type f \( "${name_args[@]:1}" \) "${excl_args[@]}" 2>/dev/null | sort
}

# Prompt text: non-blank lines of every prompts/*.txt, one line in the report.
prompt_lines=0
for f in "$PROMPT_DIR"/*.txt; do
  [[ -f "$f" ]] || continue
  prompt_lines=$((prompt_lines + $(grep -cv '^[[:space:]]*$' "$f" || true)))
done

files="$(list_files)"
if [[ -z "$files" ]]; then
  echo "No code files found yet."
  printf 'Prompt text (reported separately, not code): %d non-blank lines in %s/*.txt\n' "$prompt_lines" "$PROMPT_DIR"
  exit 0
fi

if [[ "${LOC_FALLBACK:-0}" != 1 ]] && command -v npx >/dev/null 2>&1 && command -v perl >/dev/null 2>&1; then
  # cloc counts code lines only (no blanks, no comments).
  list="$(mktemp)"; trap 'rm -f "$list"' EXIT
  printf '%s\n' "$files" > "$list"
  npx --yes cloc@2.12.0-cloc --quiet --list-file="$list" --by-file-by-lang
else
  # Fallback: non-blank lines that are not obviously comments (//, /*, *, */). Approximate.
  echo "cloc unavailable; using find/grep fallback (non-blank, non-comment lines, approximate)"
  total=0
  while IFS= read -r f; do
    n="$(grep -cvE '^\s*($|//|/\*|\*|\*/)' "$f" || true)"
    printf '%6d  %s\n' "$n" "$f"
    total=$((total + n))
  done <<< "$files"
  printf '%6d  TOTAL\n' "$total"
fi

printf 'Prompt text (reported separately, not code): %d non-blank lines in %s/*.txt\n' "$prompt_lines" "$PROMPT_DIR"
