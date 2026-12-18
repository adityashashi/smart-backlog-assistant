#!/usr/bin/env bash
# PreToolUse guard (Read|Edit|MultiEdit|Write|NotebookEdit|Bash).
# Blocks with exit 2 (the reason on stderr goes back to Claude):
#   1. any access to .env / .env.* files (.env.example is allowed: it holds variable names only)
#   2. content or commands carrying something that looks like a real Anthropic key (sk-ant-...)
#   3. curl/wget piped into a shell
#   4. force pushes (plain pushes are allowed: the user asked for every commit to be pushed)
# Needs jq. Without it, falls back to coarse raw-text checks rather than failing open.
set -euo pipefail
set -f # command tokens are split below; no globbing

INPUT="$(cat)"

block() {
  echo "BLOCKED by .claude/hooks/guard-paths.sh: $1" >&2
  exit 2
}

ENV_MSG="env files hold secrets and are off-limits to agents. Variable names live in .env.example; ask the user to set real values."
# Placeholders such as sk-ant-REPLACE_ME or sk-test-key stay allowed: a real key has a long random tail.
SECRET_RE='sk-ant-[A-Za-z0-9_-]{20,}'
SECRET_MSG="content looks like a real Anthropic API key. Keys come only from the environment; use a placeholder such as 'sk-test-key' in tests."
PIPE_RE='(curl|wget)[^|;&]*\|[[:space:]]*(sudo[[:space:]]+)?(ba|z|da|k)?sh([[:space:]]|$)'
# Force pushes only (the user authorised plain pushes), also with options before the subcommand.
PUSH_RE='(^|[;&|(`]|\$\()[[:space:]]*git([[:space:]]+(-C[[:space:]]+[^[:space:]]+|-[^[:space:]]+))*[[:space:]]+push([[:space:]]+[^;&|]*)?[[:space:]](-f|--force|--force-with-lease)([[:space:]=]|$)'
PUSH_MSG="force pushes rewrite shared history and are not allowed. Push normally."

# Is $1 a real env file? (.env, .env.local, .env.production ... but not .env.example)
is_env_path() {
  local b="${1##*/}"
  [[ "$b" == ".env.example" ]] && return 1
  [[ "$b" == ".env" || "$b" == .env.* ]]
}

if ! command -v jq >/dev/null 2>&1; then
  if printf '%s' "$INPUT" | grep -qE '"(file_path|notebook_path)"[[:space:]]*:[[:space:]]*"[^"]*\.env(\.[A-Za-z0-9_-]+)?"' &&
    ! printf '%s' "$INPUT" | grep -qE '\.env\.example"'; then
    block "$ENV_MSG"
  fi
  printf '%s' "$INPUT" | grep -qE "$SECRET_RE" && block "$SECRET_MSG"
  printf '%s' "$INPUT" | grep -qE '"command"[[:space:]]*:[[:space:]]*"[^"]*git[[:space:]]+push[^"]*[[:space:]](-f|--force)' && block "$PUSH_MSG"
  exit 0
fi

get() { printf '%s' "$INPUT" | jq -r "$1 // empty | if type == \"string\" then . else tojson end" 2>/dev/null || true; }

TOOL="$(get .tool_name)"
case "$TOOL" in
  Read | Edit | MultiEdit | Write | NotebookEdit)
    for p in "$(get .tool_input.file_path)" "$(get .tool_input.notebook_path)"; do
      if [[ -n "$p" ]] && is_env_path "$p"; then block "$ENV_MSG ($p)"; fi
    done
    if [[ "$TOOL" != "Read" ]]; then
      body="$(get .tool_input.content)$(get .tool_input.new_string)$(get .tool_input.edits)$(get .tool_input.new_source)"
      if printf '%s' "$body" | grep -qE "$SECRET_RE"; then block "$SECRET_MSG"; fi
    fi
    ;;
  Bash)
    cmd="$(get .tool_input.command)"
    # Any token naming an env file blocks (cat .env, source ./.env); .env.example, dotenv, .envrc pass.
    for tok in $(printf '%s' "$cmd" | tr -s " \t\n;|&<>()\"'=\`" '\n'); do
      if is_env_path "$tok"; then block "$ENV_MSG (command references $tok)"; fi
    done
    if printf '%s' "$cmd" | grep -qE "$PIPE_RE"; then
      block "piping a download into a shell is not allowed. Download, read, then run explicitly, or add a pinned dependency."
    fi
    if printf '%s' "$cmd" | grep -qE "$PUSH_RE"; then block "$PUSH_MSG"; fi
    if printf '%s' "$cmd" | grep -qE "$SECRET_RE"; then block "$SECRET_MSG"; fi
    ;;
esac
exit 0
