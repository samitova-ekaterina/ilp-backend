#!/usr/bin/env bash
# Sets the tag develop on the image that the job has just deployed, by its checksum, and writes whether the tag was moved.
# The job runs it only after the new version answers on Render, so the tag always names an image that has started there.
# Tested by the job Pipeline steps: .github/tests/move-develop-tag.bats.
set -eu
# shellcheck source-path=SCRIPTDIR source=registry.sh
source "$(dirname "$0")/registry.sh"

# COMMIT and ADDRESS: the commit and the image with its checksum that choose-image.sh or earlier-image.sh picked.
commit="${COMMIT:-}"
address="${ADDRESS:-}"
if [[ ! "$commit" =~ ^[0-9a-f]{40}$ || ! "$address" =~ ^"$IMAGE"@sha256:[0-9a-f]{64}$ ]]; then
  echo "The step got no deployed image; the tag develop is not moved."
  exit 1
fi

# Where the tag stands now: only the answer that there is no such tag means that there is no tag develop yet.
status=0
current=$(digest_of "$IMAGE:develop") || status=$?
if [[ "$status" -eq 0 ]]; then
  before="$IMAGE@$current"
elif [[ "$status" -eq 2 ]]; then
  before=""
else
  echo "The registry did not say where the tag develop stands; the tag is not moved."
  exit 1
fi

if [[ "$before" = "$address" ]]; then
  echo "The tag develop already names the image of $commit; nothing is written."
  echo "develop=kept" >> "$GITHUB_OUTPUT"
else
  if ! write_tag "$IMAGE:develop" "$address" "$commit" "the tag develop" "the image of $commit"; then
    exit 1
  fi
  echo "The tag develop names the image of $commit now."
  echo "develop=moved" >> "$GITHUB_OUTPUT"
fi
