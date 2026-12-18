#!/usr/bin/env bash
# Run the backend's Maven wrapper with every argument passed through, from any directory.
#
#   scripts/mvn.sh -B -q verify
#   scripts/mvn.sh -B test -Dtest=QuoteMatcherTest
#   scripts/mvn.sh -B spotless:apply
#
# Runner selection (override with MVN_MODE=local|docker):
#   - local:  a working JDK 25+ on PATH. `command -v java` is not enough: macOS ships a /usr/bin/java
#             stub that exists but fails with "Unable to locate a Java Runtime", so we ask for the version.
#   - docker: otherwise (the dev machine has no JDK, D-08). Same image as the Dockerfile's build stage;
#             the named volume `sba-m2` caches ~/.m2 between runs so only the first build downloads.
# `spring-boot:run` in docker mode publishes port 8080 so `curl localhost:8080/api/...` works; with
# -Dspring-boot.run.arguments="--eval ..." it runs the CLI on the current source instead (no port).
# No env vars are forwarded into the container, so docker runs are always keyless (mock mode).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
IMAGE="maven:3.10.3-eclipse-temurin-25"

java_major() {
  java -version 2>&1 | awk -F'"' '/version/ {split($2, v, "."); print v[1]; exit}'
}

mode="${MVN_MODE:-}"
if [[ -z "$mode" ]]; then
  major="$(command -v java >/dev/null 2>&1 && java_major || true)"
  if [[ "$major" =~ ^[0-9]+$ ]] && (( major >= 25 )); then mode=local; else mode=docker; fi
fi

case "$mode" in
  local)
    cd "$ROOT/backend"
    exec ./mvnw "$@"
    ;;
  docker)
    # Publish 8080 only for the web server: spring-boot:run without CLI arguments.
    ports=() run=0 cli=0
    for a in "$@"; do
      [[ "$a" == "spring-boot:run" ]] && run=1
      [[ "$a" == -Dspring-boot.run.arguments=* ]] && cli=1
    done
    (( run && !cli )) && ports=(-p 8080:8080)
    exec docker run --rm ${ports[@]+"${ports[@]}"} \
      -v "$ROOT":/w -w /w/backend \
      -v sba-m2:/root/.m2 \
      "$IMAGE" ./mvnw "$@"
    ;;
  *)
    echo "MVN_MODE must be 'local' or 'docker' (got '$mode')" >&2
    exit 2
    ;;
esac
