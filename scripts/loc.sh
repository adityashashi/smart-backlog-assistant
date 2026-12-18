#!/usr/bin/env bash
# Print the SDD §16 LOC table (D-10): code lines per component (cloc: no blanks, no comments), budget vs
# actual, split into the core and supporting tiers. Excluded: tests, build files, package-info.java,
# main.tsx, setupTests.ts, CSS, JSON. Prompt text is not code: it gets its own line, never added to a total.
# Without npx/perl (or with LOC_FALLBACK=1) an approximate grep count replaces cloc.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

J=backend/src/main/java/com/smartbacklog
PROMPT_DIR=backend/src/main/resources/prompts
# tier;component;budget;path regex (SDD §16)
RULES="Core;Models;90;^$J/model/
Core;AI client + prompts code;170;^$J/(ai/|config/AiConfig\.java)
Core;Pipeline;70;^$J/pipeline/
Core;UI components;200;^frontend/src/(components/|App\.tsx|api\.ts)
Supporting;Input;110;^$J/input/
Supporting;Validation;120;^$J/validation/
Supporting;Render;50;^$J/render/
Supporting;Eval;120;^$J/eval/
Supporting;API + CLI + config + main;140;^$J/(api/|cli/|config/AppProperties\.java|SmartBacklogApplication\.java)
Boilerplate;Type mirrors (types.ts);-;^frontend/src/types\.ts"

files="$(find "$J" frontend/src -type f \( -name '*.java' -o -name '*.ts' -o -name '*.tsx' \) \
  ! -name package-info.java ! -name '*.test.ts' ! -name '*.test.tsx' ! -name setupTests.ts \
  ! -name main.tsx ! -name vite-env.d.ts | sort)"

# One "file,code" line per file.
if [[ "${LOC_FALLBACK:-0}" != 1 ]] && command -v npx >/dev/null && command -v perl >/dev/null; then
  list="$(mktemp)"; trap 'rm -f "$list"' EXIT
  printf '%s\n' "$files" > "$list"
  counts="$(npx --yes cloc@2.12.0-cloc --quiet --by-file --csv --list-file="$list" | awk -F, 'NR > 1 && $1 != "SUM" { print $2 "," $5 }')"
else
  echo "cloc unavailable: approximate count (non-blank lines not starting with //, /*, *)"
  counts="$(while IFS= read -r f; do echo "$f,$(grep -cvE '^\s*($|//|/\*|\*)' "$f" || true)"; done <<< "$files")"
fi

awk -F, '
  FNR == NR { n++; split($0, f, ";"); tier[n] = f[1]; name[n] = f[2]; budget[n] = f[3]; re[n] = f[4]; next }
  { for (i = 1; i <= n; i++) if ($1 ~ re[i]) { got[i] += $2; next }
    other += $2; print "unassigned: " $1 > "/dev/stderr" }
  END {
    printf "%-11s %-28s %6s %6s\n", "Tier", "Component", "Budget", "Actual"
    for (i = 1; i <= n; i++) {
      bt += budget[i]; at += got[i]
      printf "%-11s %-28s %6s %6d\n", tier[i], name[i], budget[i], got[i]
      if (tier[i] != "Boilerplate" && tier[i + 1] != tier[i]) { printf "%-11s %-28s %6s %6d\n", tier[i], "TOTAL", "~" bt, at; bt = at = 0 }
    }
    if (other) printf "%-11s %-28s %6s %6d\n", "Other", "unassigned (see stderr)", "-", other
  }' <(echo "$RULES") <(echo "$counts")

prompt_lines="$(cat "$PROMPT_DIR"/*.txt 2>/dev/null | grep -cv '^[[:space:]]*$' || true)"
printf 'Prompt text (not code): %d non-blank lines in %s/*.txt\n' "$prompt_lines" "$PROMPT_DIR"
