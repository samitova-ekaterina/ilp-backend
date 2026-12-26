#!/usr/bin/env bash
# Picks the image to deploy: the image of the newest commit of develop that has an image in the registry, that is,
# of the newest commit of develop whose checks are all green, and writes the commit and the address with the checksum.
# The deploy job runs one at a time and this script picks the commit anew each time, so neither a late run of an older commit
# nor a red newer commit deploys an older image. Tested by the job Pipeline steps: .github/tests/choose-image.bats.
set -eu
# A command can fail without a word; its text goes to the log as it stands here, without the values.
trap 'echo "A command of choose-image.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR
# shellcheck source-path=SCRIPTDIR source=registry.sh
source "$(dirname "$0")/registry.sh"

limit=30
lookup="$(dirname "$0")/find-image.sh"

# Only the commits of develop itself, newest first: the commits of merged branches have no image of their own. The whole name of the branch:
# a tag with the name develop would be taken before it.
git fetch --quiet --no-tags --depth="$limit" origin refs/heads/develop
history=$(git rev-list --first-parent --max-count="$limit" FETCH_HEAD)

target=""
count=0
while IFS= read -r commit; do
  if [[ ! "$commit" =~ ^[0-9a-f]{40}$ ]]; then
    echo "The history of develop gave a line that is not a commit: '$commit'; nothing is deployed."
    exit 1
  fi
  count=$((count + 1))
  answer="$RUNNER_TEMP/lookup-$count"
  : > "$answer"
  # The same lookup as before a push: only the line "not found" for this commit means that it has no image.
  if ! GITHUB_SHA="$commit" GITHUB_OUTPUT="$answer" bash "$lookup"; then
    echo "The registry gave no clear answer about the image of $commit; nothing is deployed."
    exit 1
  fi
  found=$(cat "$answer")
  case "$found" in
    found=true)
      target="$commit"
      break
      ;;
    # Only this answer lets the commit before it take the place.
    found=false) ;;
    *)
      echo "The lookup did not say whether the image of $commit exists: '$found'; nothing is deployed."
      exit 1
      ;;
  esac
done <<< "$history"

if [[ -z "$target" ]]; then
  echo "None of the $count newest commits of develop has an image in the registry; nothing is deployed."
  exit 1
fi
# The checksum is read from the registry, so the deployment and the tag name exactly the image that is stored there.
status=0
digest=$(digest_of "$IMAGE:$target") || status=$?
if [[ "$status" -ne 0 ]]; then
  echo "The checksum of the image of $target was not read; nothing is deployed."
  exit 1
fi
address="$IMAGE@$digest"
if [[ "$target" != "$GITHUB_SHA" ]]; then
  echo "The newest commit of develop with an image is $target, not the commit of this run, $GITHUB_SHA."
fi
echo "The image to deploy: $address, of the commit $target."
echo "commit=$target" >> "$GITHUB_OUTPUT"
echo "address=$address" >> "$GITHUB_OUTPUT"
