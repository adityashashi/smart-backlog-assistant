#!/usr/bin/env bash
# Run the Smart Backlog Assistant CLI (D-19), passing every argument through.
#
#   scripts/run-cli.sh --input=samples/inputs/01-pocketly-sprint-planning.md \
#                      --backlog=samples/backlogs/01-pocketly.backlog.json --out=out/01
#   scripts/run-cli.sh --eval
#
# Paths are relative to the repo root. Runner selection (override with RUN_CLI_MODE=docker|local):
#   - local:  a JDK 25+ on PATH; builds backend/target/*.jar with ./mvnw if it is missing.
#   - docker: otherwise; `docker compose run --build` rebuilds the image first (cached layers make this quick),
#             so code changes never run against a stale image. Samples are baked into the image; compose
#             mounts ./out at /app/out.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
mkdir -p out

java_major() {
  java -version 2>&1 | awk -F'"' '/version/ {split($2, v, "."); print v[1]; exit}'
}

mode="${RUN_CLI_MODE:-}"
if [[ -z "$mode" ]]; then
  if command -v java >/dev/null 2>&1 && [[ "$(java_major)" -ge 25 ]]; then
    mode=local
  else
    mode=docker
  fi
fi

case "$mode" in
  local)
    jar="$(ls backend/target/smart-backlog-assistant-*.jar 2>/dev/null | head -n1 || true)"
    if [[ -z "$jar" ]]; then
      echo "Building backend jar..." >&2
      (cd backend && ./mvnw -B -q -DskipTests package)
      jar="$(ls backend/target/smart-backlog-assistant-*.jar | head -n1)"
    fi
    exec java -jar "$jar" --spring.profiles.active=cli "$@"
    ;;
  docker)
    # Run as the host user so files written to out/ are owned by you (compose mounts ./out at /app/out).
    exec docker compose run --build --rm --no-deps \
      --user "$(id -u):$(id -g)" \
      app --spring.profiles.active=cli "$@"
    ;;
  *)
    echo "RUN_CLI_MODE must be 'docker' or 'local' (got '$mode')" >&2
    exit 2
    ;;
esac
