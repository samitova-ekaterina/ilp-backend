#!/usr/bin/env bash
# Sets the tag develop on the image of the newest commit of develop that has an image in the registry, that is,
# of the newest commit of develop whose checks are all green, and writes which commit the tag names.
# The job runs one at a time and this script picks the commit anew each time, so neither a late run of an older commit
# nor a red newer commit leaves the tag on an older image.
# Tested by the job Pipeline steps: .github/tests/move-develop-tag.bats.
set -eu

limit=30
log="$RUNNER_TEMP/develop-tag.log"
lookup="$(dirname "$0")/find-image.sh"

# Only the commits of develop itself, newest first: the commits of merged branches have no image of their own.
git fetch --quiet --no-tags --depth="$limit" origin develop
history=$(git rev-list --first-parent --max-count="$limit" FETCH_HEAD)

target=""
count=0
while IFS= read -r commit; do
  if [[ ! "$commit" =~ ^[0-9a-f]{40}$ ]]; then
    echo "The history of develop gave a line that is not a commit: '$commit'; the tag develop is not moved."
    exit 1
  fi
  count=$((count + 1))
  answer="$RUNNER_TEMP/lookup-$count"
  : > "$answer"
  # The same lookup as before a push: only the line "not found" for this commit means that it has no image.
  if ! GITHUB_SHA="$commit" GITHUB_OUTPUT="$answer" bash "$lookup"; then
    echo "The registry gave no clear answer about the image of $commit; the tag develop is not moved."
    exit 1
  fi
  if [[ "$(cat "$answer")" = found=true ]]; then
    target="$commit"
    break
  fi
done <<< "$history"

if [[ -z "$target" ]]; then
  echo "None of the $count newest commits of develop has an image in the registry; the tag develop is not moved."
  exit 1
fi
# The checksum is read from the registry, so the tag names exactly the image that is stored there.
address="$IMAGE@$(docker buildx imagetools inspect "$IMAGE:$target" | awk '/^Digest:/ {print $2; exit}')"
if [[ ! "$address" =~ @sha256:[0-9a-f]{64}$ ]]; then
  echo "The checksum of the image of $target was not read; the address is '$address'."
  exit 1
fi

# Where the tag stands now: only the line "not found" means that there is no tag develop yet.
before=""
if docker buildx imagetools inspect "$IMAGE:develop" > "$log" 2>&1; then
  before="$IMAGE@$(awk '/^Digest:/ {print $2; exit}' "$log")"
elif ! grep -q -i -x -F -e "ERROR: $IMAGE:develop: not found" "$log"; then
  cat "$log"
  echo "The registry did not say where the tag develop stands; the tag is not moved."
  exit 1
fi

if [[ "$before" = "$address" ]]; then
  echo "The tag develop already names the image of $target; nothing is written."
  echo "develop=kept" >> "$GITHUB_OUTPUT"
else
  # From here on a failure may leave the tag on the image before or on the new one: the summary then says the move is not confirmed.
  echo "attempt=$target" >> "$GITHUB_OUTPUT"
  # Without this option the command would wrap the image into a new list with another checksum.
  if ! docker buildx imagetools create --prefer-index=false --tag "$IMAGE:develop" "$address"; then
    echo "The write of the tag develop failed; whether it moved to the image of $target is not known."
    exit 1
  fi
  if ! docker buildx imagetools inspect "$IMAGE:develop" > "$log" 2>&1; then
    cat "$log"
    echo "The tag develop was written, but the registry did not show it afterwards; whether it names the image of $target is not known."
    exit 1
  fi
  moving="$IMAGE@$(awk '/^Digest:/ {print $2; exit}' "$log")"
  if [[ "$moving" != "$address" ]]; then
    echo "The tag develop does not name the image of $target after the write: '$moving'."
    exit 1
  fi
  echo "The tag develop names the image of $target now."
  echo "develop=moved" >> "$GITHUB_OUTPUT"
fi
if [[ "$target" != "$GITHUB_SHA" ]]; then
  echo "The tag follows the newest commit of develop with an image, not the commit of this run, $GITHUB_SHA."
fi
echo "commit=$target" >> "$GITHUB_OUTPUT"
echo "address=$address" >> "$GITHUB_OUTPUT"
