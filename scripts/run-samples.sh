#!/usr/bin/env bash
# Run the CLI over the three samples via scripts/run-cli.sh, writing out/sample-{1,2,3}.
# Extra arguments pass through to every run. The AI mode follows the environment (APP_AI_MODE, ANTHROPIC_API_KEY):
#   APP_AI_MODE=mock scripts/run-samples.sh
# The input/backlog pairs mirror the "input"/"backlog" headers of samples/rubrics/sample-N.json.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

samples=(
  "1 01-pocketly-sprint-planning.md 01-pocketly.backlog.json"
  "2 02-careslot-booking-prd.pdf 02-careslot.backlog.json"
  "3 03-platform-requests-slack.txt 03-devplatform.backlog.json"
)
for s in "${samples[@]}"; do
  read -r n input backlog <<< "$s"
  echo "== sample-$n ($input)" >&2
  scripts/run-cli.sh --input="samples/inputs/$input" --backlog="samples/backlogs/$backlog" --out="out/sample-$n" "$@"
done
