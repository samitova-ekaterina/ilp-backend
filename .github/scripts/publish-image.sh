#!/usr/bin/env bash
# Pushes the image of this commit unless the registry has it or adds a version tag to the published image,
# and writes the address with the checksum. The tag develop is set after the deployment: .github/scripts/move-develop-tag.sh.
# Tested by the job Pipeline steps: .github/tests/publish-image.bats.
set -eu
# A command can fail without a word; its text goes to the log as it stands here, without the values.
trap 'echo "A command of publish-image.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR
# shellcheck source-path=SCRIPTDIR source=registry.sh
source "$(dirname "$0")/registry.sh"

if [[ "$FOUND" = true ]]; then
  # The image of this commit is already published: a rerun or a version keeps its checksum.
  echo "again=true" >> "$GITHUB_OUTPUT"
elif [[ "$FOUND" != false ]]; then
  # Only the answer of the lookup that the image is missing allows a push; no answer is not that answer.
  echo "The step that looks for the image gave no answer; nothing is published."
  exit 1
elif [[ "$GITHUB_REF_TYPE" = tag ]]; then
  echo "The image of this commit is not in the registry; a version is set only on a commit of develop whose image is published."
  exit 1
else
  docker load --input image.tar
  # From here on a failure may leave the image in the registry or not: the summary then says that the push is not confirmed.
  echo "attempt=$GITHUB_SHA" >> "$GITHUB_OUTPUT"
  if ! docker push "$IMAGE:$GITHUB_SHA"; then
    echo "The push of the image of this commit failed; whether the registry has it is not known."
    exit 1
  fi
fi
# The checksum is read from the registry, so the address names the image that is stored there.
status=0
digest=$(digest_of "$IMAGE:$GITHUB_SHA") || status=$?
if [[ "$status" -ne 0 ]]; then
  echo "The checksum of the image was not read; no address is given."
  exit 1
fi
address="$IMAGE@$digest"
if [[ "$GITHUB_REF_TYPE" = tag ]]; then
  if ! write_tag "$IMAGE:$GITHUB_REF_NAME" "$address" "$GITHUB_REF_NAME" "the version $GITHUB_REF_NAME" "the image of the commit"; then
    exit 1
  fi
fi
echo "The image in the registry: $address"
echo "address=$address" >> "$GITHUB_OUTPUT"
