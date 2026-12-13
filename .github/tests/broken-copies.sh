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
  copy="$work/$copies-$script"
  content=$(cat "$scripts/$script")
  # The text must stand in the script exactly once, otherwise the copy would not be the broken one that is meant.
  if [[ "$(grep -c -F -e "$old" "$scripts/$script")" -ne 1 ]]; then
    echo "Broken copy '$name': the text to break is not found exactly once in $script; the script has changed, update this copy."
    return
  fi
  printf '%s\n' "${content/"$old"/"$new"}" > "$copy"
  local variable=FIND_IMAGE
  if [[ "$script" = publish-image.sh ]]; then variable=PUBLISH_IMAGE; fi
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
breaks "a rerun of an older commit moves the tag develop back" publish-image.sh "$tests/publish-image.bats" \
  'if [[ "$head" = "$GITHUB_SHA" ]]; then' 'if true; then'
breaks "the tag develop is not compared with the checksum" publish-image.sh "$tests/publish-image.bats" \
  'if [[ "$moving" != "$address" ]]; then' 'if false; then'
breaks "a version moves the tag develop" publish-image.sh "$tests/publish-image.bats" \
  'elif [[ "$GITHUB_REF_NAME" = develop ]]; then' $'fi\nif true; then'
breaks "an unknown newest commit of develop is accepted" publish-image.sh "$tests/publish-image.bats" \
  'if [[ ! "$head" =~ ^[0-9a-f]{40}$ ]]; then' 'if false; then'

echo "Broken copies caught by the tests: $caught of $copies."
if [[ -n "${GITHUB_OUTPUT:-}" ]]; then
  echo "copies=$copies" >> "$GITHUB_OUTPUT"
  echo "caught=$caught" >> "$GITHUB_OUTPUT"
fi
[[ "$caught" -eq "$copies" ]]
