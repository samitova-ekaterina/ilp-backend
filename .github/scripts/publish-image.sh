#!/usr/bin/env bash
# Pushes the image of this commit unless the registry has it or adds a version tag to the published image,
# and writes the address with the checksum. The tag develop is set by the next job: .github/scripts/move-develop-tag.sh.
# Tested by the job Pipeline steps: .github/tests/publish-image.bats.
set -eu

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
  docker push "$IMAGE:$GITHUB_SHA"
fi
# The checksum is read from the registry, so the address names the image that is stored there.
address="$IMAGE@$(docker buildx imagetools inspect "$IMAGE:$GITHUB_SHA" | awk '/^Digest:/ {print $2; exit}')"
if [[ ! "$address" =~ @sha256:[0-9a-f]{64}$ ]]; then
  echo "The checksum of the image was not read; the address is '$address'."
  exit 1
fi
if [[ "$GITHUB_REF_TYPE" = tag ]]; then
  # Without this option the command would wrap the image into a new list with another checksum.
  docker buildx imagetools create --prefer-index=false --tag "$IMAGE:$GITHUB_REF_NAME" "$address"
  version="$IMAGE@$(docker buildx imagetools inspect "$IMAGE:$GITHUB_REF_NAME" | awk '/^Digest:/ {print $2; exit}')"
  if [[ "$version" != "$address" ]]; then
    echo "The version $GITHUB_REF_NAME does not name the image of the commit: '$version'."
    exit 1
  fi
fi
echo "The image in the registry: $address"
echo "address=$address" >> "$GITHUB_OUTPUT"
