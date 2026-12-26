#!/usr/bin/env bash
# Asks the registry whether the image of this commit exists and writes found=true or found=false to the step output.
# Tested by the job Pipeline steps: .github/tests/find-image.bats and .github/tests/registry-answers.bats.
set -eu
# A command can fail without a word; its text goes to the log as it stands here, without the values.
trap 'echo "A command of find-image.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR
# shellcheck source-path=SCRIPTDIR source=registry.sh
source "$(dirname "$0")/registry.sh"

reference="$IMAGE:$GITHUB_SHA"
log="$RUNNER_TEMP/lookup.log"
# The messages of this tool decide what the step does, so its version goes to the log.
docker buildx version || true
refused=0
for attempt in 1 2 3; do
  if docker buildx imagetools inspect "$reference" > "$log" 2>&1; then
    echo "found=true" >> "$GITHUB_OUTPUT"
    exit 0
  fi
  cat "$log"
  # Only the answer that there is no such tag means that the image is missing; any other message is unclear and is asked again.
  if says_missing "$reference" "$log"; then
    echo "found=false" >> "$GITHUB_OUTPUT"
    exit 0
  fi
  if grep -q -i -e 'denied' -e 'unauthorized' -e 'forbidden' "$log"; then refused=$((refused + 1)); fi
  if [[ "$attempt" -lt 3 ]]; then sleep 30; fi
done
# A refusal does not prove that the image is missing, so a push after it could replace a published image.
if [[ "$refused" -eq 3 ]]; then
  echo "The registry refused three times to show the image of this commit; nothing is published."
else
  echo "The registry did not answer whether the image of this commit exists; nothing is published."
fi
exit 1
