#!/usr/bin/env bash
# Breaks copies of the scripts on purpose, one mistake per copy, and checks that the tests fail on every broken copy.
# The job Pipeline steps runs it after the tests have passed on the real scripts; a copy that the tests miss fails the job.
# shellcheck disable=SC2016 # the texts to break are written as they stand in the scripts, with their $ signs
set -eu

tests="$(cd "$(dirname "$0")" && pwd)"
scripts="$tests/../scripts"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
copies=0
caught=0

# breaks <name> <script> <tests to run> <text in the script> <text of the broken copy>
breaks() {
  local name="$1" script="$2" files="$3" old="$4" new="$5" copy content out failed
  copies=$((copies + 1))
  # Each copy has a folder of its own with the other scripts next to it, as the script of the tag develop needs the lookup.
  mkdir "$work/$copies"
  cp "$scripts"/*.sh "$work/$copies/"
  copy="$work/$copies/$script"
  content=$(cat "$scripts/$script")
  # The text must stand in the script exactly once, otherwise the copy would not be the broken one that is meant.
  if [[ "$(grep -c -F -e "$old" "$scripts/$script")" -ne 1 ]]; then
    echo "Broken copy '$name': the text to break is not found exactly once in $script; the script has changed, update this copy."
    return
  fi
  printf '%s\n' "${content/"$old"/"$new"}" > "$copy"
  local variable=FIND_IMAGE
  if [[ "$script" = publish-image.sh ]]; then variable=PUBLISH_IMAGE; fi
  if [[ "$script" = move-develop-tag.sh ]]; then variable=MOVE_DEVELOP_TAG; fi
  # shellcheck disable=SC2086 # the list of test files is split into words on purpose
  out=$(env "$variable=$copy" bats --formatter tap $files 2>&1) || true
  # A failure to start a whole test file is not a catch: only the failures of the tests themselves count.
  failed=$(grep '^not ok ' <<< "$out" | grep -c -v -e 'setup_file failed' -e 'teardown_file failed' || true)
  if [[ "$failed" -gt 0 ]]; then
    caught=$((caught + 1))
    echo "Broken copy '$name': caught. Tests that failed on it: $failed"
    grep '^not ok ' <<< "$out" | sed 's/^not ok [0-9]* /  - /'
  else
    echo "Broken copy '$name': NOT CAUGHT, every test passed on it."
    echo "$out"
  fi
}

breaks "the old wide rule for a missing image" find-image.sh "$tests/find-image.bats" \
  'grep -q -i -x -F -e "ERROR: $reference: not found" "$log"' \
  "grep -q -i -e ': not found' -e 'manifest unknown' -e 'name unknown' \"\$log\""
breaks "two questions instead of three" find-image.sh "$tests/find-image.bats" \
  'for attempt in 1 2 3; do' 'for attempt in 1 2; do'
breaks "a refusal is taken for a missing image" find-image.sh "$tests/find-image.bats $tests/registry-answers.bats" \
  'refused=$((refused + 1)); fi' 'echo "found=false" >> "$GITHUB_OUTPUT"; exit 0; fi'
breaks "no pause between the questions" find-image.sh "$tests/find-image.bats" \
  'sleep 30' 'sleep 0'
breaks "another line is waited for instead of the real answer 404 of docker buildx" find-image.sh "$tests/registry-answers.bats" \
  '"ERROR: $reference: not found"' '"ERROR: $reference: manifest unknown"'
breaks "a push without an answer of the lookup" publish-image.sh "$tests/publish-image.bats" \
  'elif [[ "$FOUND" != false ]]; then' 'elif false; then'
breaks "a version on a missing image is built and pushed" publish-image.sh "$tests/publish-image.bats" \
  'elif [[ "$GITHUB_REF_TYPE" = tag ]]; then' 'elif false; then'
breaks "the version is not compared with the checksum" publish-image.sh "$tests/publish-image.bats" \
  'if [[ "$version" != "$address" ]]; then' 'if false; then'
breaks "the checksum is read from another image than the one of the commit" publish-image.sh "$tests/publish-image.bats" \
  'imagetools inspect "$IMAGE:$GITHUB_SHA"' 'imagetools inspect "$IMAGE:latest"'
breaks "the version is checked on another image" publish-image.sh "$tests/publish-image.bats" \
  'imagetools inspect "$IMAGE:$GITHUB_REF_NAME"' 'imagetools inspect "$IMAGE:latest"'
breaks "the tag develop follows the commit of the run instead of the newest commit with an image" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'done <<< "$history"' 'done <<< "$GITHUB_SHA"'
breaks "the commits of merged branches are walked too" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'git rev-list --first-parent --max-count=' 'git rev-list --max-count='
breaks "a failed fetch of develop is passed over" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'git fetch --quiet --no-tags --depth="$limit" origin develop' 'git fetch --quiet --no-tags --depth="$limit" origin develop || true'
breaks "a line that is not a commit is asked about" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'if [[ ! "$commit" =~ ^[0-9a-f]{40}$ ]]; then' 'if false; then'
breaks "a refusal on the way is taken for a commit without an image" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'if ! GITHUB_SHA="$commit" GITHUB_OUTPUT="$answer" bash "$lookup"; then' 'if ! GITHUB_SHA="$commit" GITHUB_OUTPUT="$answer" bash "$lookup" && false; then'
breaks "the checksum is read from another image than the chosen one" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'imagetools inspect "$IMAGE:$target"' 'imagetools inspect "$IMAGE:latest"'
breaks "an unclear answer about the tag develop is taken for no tag" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'elif ! grep -q -i -x -F -e "ERROR: $IMAGE:develop: not found" "$log"; then' 'elif false; then'
breaks "a tag that already names the image is written again" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'if [[ "$before" = "$address" ]]; then' 'if false; then'
breaks "the tag develop is not compared with the checksum after the write" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'if [[ "$moving" != "$address" ]]; then' 'if false; then'
breaks "the start of the write is not marked in the step output" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'echo "attempt=$target" >> "$GITHUB_OUTPUT"' ':'
breaks "a failed write of the tag is passed over" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'if ! docker buildx imagetools create --prefer-index=false --tag "$IMAGE:develop" "$address"; then' 'if ! docker buildx imagetools create --prefer-index=false --tag "$IMAGE:develop" "$address" && false; then'
breaks "a failed read after the write is taken for a tag on another image" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'if ! docker buildx imagetools inspect "$IMAGE:develop" > "$log" 2>&1; then' 'if false; then'

echo "Broken copies caught by the tests: $caught of $copies."
if [[ -n "${GITHUB_OUTPUT:-}" ]]; then
  echo "copies=$copies" >> "$GITHUB_OUTPUT"
  echo "caught=$caught" >> "$GITHUB_OUTPUT"
fi
[[ "$caught" -eq "$copies" ]]
