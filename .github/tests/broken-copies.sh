#!/usr/bin/env bash
# Breaks copies of the scripts, of the Java programs, of the workflows, of build.gradle and of the Compose file on purpose, one mistake per copy, and checks that the tests fail on every broken copy.
# The job Pipeline steps runs it after the tests have passed on the real scripts; a copy that the tests miss fails the job.
# REPORTS: the folder of the reports of those tests; the job writes them to build/pipeline-tests, one report.xml for each of the three groups.
# AT_ONCE: how many copies are tried at the same time; the machine of the job has four processors.
# PART and PARTS: the job runs on several machines at once, and each takes its share of the copies; without them all are tried.
# shellcheck disable=SC2016 # the texts to break are written as they stand in the scripts, with their $ signs
set -eu

tests="$(cd "$(dirname "$0")" && pwd)"
scripts="$tests/../scripts"
workflow="$tests/../workflows/checks.yml"
logs_workflow="$tests/../workflows/send-logs.yml"
return_workflow="$tests/../workflows/return.yml"
reports="${REPORTS:-$tests/../../build/pipeline-tests}"

# Every file of tests must have passed on the real scripts before: a test that fails always would look like a catch.
for file in "$tests"/*.bats; do
  name=$(basename "$file")
  suites=$(grep -h -s -F -e "<testsuite name=\"$name\" " "$reports"/{fake-commands,run-rules,fake-registry}/report.xml || true)
  if [[ -z "$suites" ]] || grep -q -v -E ' tests="[1-9][0-9]*" failures="0" errors="0" skipped="0" ' <<< "$suites"; then
    echo "The reports in build/pipeline-tests do not say that $name has passed on the real scripts, so the broken copies are not tried."
    exit 1
  fi
done

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
# Git on Windows gives this file its own ends of lines, and a text of two lines would not be found in it.
compose="$work/docker-compose.yml"
tr -d '\r' < "$tests/../../docker-compose.yml" > "$compose"
at_once="${AT_ONCE:-4}"
part="${PART-1}"
parts="${PARTS-1}"
# A part that does not exist would leave its copies untried without a word.
if [[ ! "$part" =~ ^[1-9][0-9]?$ || ! "$parts" =~ ^[1-9][0-9]?$ || "$part" -gt "$parts" ]]; then
  echo "The part '$part' of '$parts' does not exist, so the broken copies are not tried."
  exit 1
fi
all=0
copies=0
caught=0
unchecked=0

# breaks starts the check of one copy and goes on; what the check says and how it ended is read at the end, in the order of the copies.
breaks() {
  all=$((all + 1))
  # The copies are dealt out in turn, so every copy is in one part only and a new one finds its part by itself.
  if (((all - 1) % parts != part - 1)); then return; fi
  copies=$((copies + 1))
  while [[ "$(jobs -p -r | wc -l)" -ge "$at_once" ]]; do
    wait -n || true
  done
  try_copy "$copies" "$@" > "$work/$copies.log" 2>&1 &
}

# ends <number> <caught, unchecked or missed>: how the check of the copy ended.
ends() {
  echo "$2" > "$work/$1.end"
}

# try_copy <number> <name> <script> <tests to run, one file on a line> <text in the script> <text of the broken copy>
try_copy() {
  local number="$1" name="$2" script="$3" files="$4" old="$5" new="$6" copy content without out failed planned passed original run_files
  # Each copy has a folder of its own with the other scripts next to it: the scripts source the shared rules and the lookup.
  mkdir "$work/$number"
  cp "$scripts"/*.sh "$scripts"/*.java "$workflow" "$logs_workflow" "$return_workflow" "$compose" "$tests/../../build.gradle" "$work/$number/"
  original="$scripts/$script"
  if [[ "$script" = *.yml ]]; then original="$tests/../workflows/$script"; fi
  if [[ "$script" = docker-compose.yml ]]; then original="$compose"; fi
  if [[ "$script" = build.gradle ]]; then original="$tests/../../build.gradle"; fi
  copy="$work/$number/$script"
  content=$(cat "$original")
  # The text must stand in the script exactly once, also within one line, otherwise the copy would not be the broken one that is meant.
  without="${content//"$old"/}"
  if [[ -z "$old" || $((${#content} - ${#without})) -ne "${#old}" ]]; then
    echo "Broken copy '$name': NOT CHECKED, the text to break is not found exactly once in $script; the script has changed, update this copy."
    ends "$number" unchecked
    return
  fi
  printf '%s\n' "${content/"$old"/"$new"}" > "$copy"
  # The tests take every script from the folder of the copy: the broken one and the real others, also the shared rules.
  mapfile -t run_files <<< "$files"
  out=$(env FIND_IMAGE="$work/$number/find-image.sh" PUBLISH_IMAGE="$work/$number/publish-image.sh" \
    MOVE_DEVELOP_TAG="$work/$number/move-develop-tag.sh" REGISTRY="$work/$number/registry.sh" \
    CHOOSE_IMAGE="$work/$number/choose-image.sh" DEPLOY="$work/$number/deploy.sh" \
    CHANGED_FILES="$work/$number/changed-files.sh" ALL_CHECKS="$work/$number/all-checks.sh" \
    CHECK_README="$work/$number/check-readme.sh" \
    NEW_ISSUES="$work/$number/new-issues.sh" PULL_IMAGES="$work/$number/pull-images.sh" \
    CRITICAL_LIBRARIES="$work/$number/critical-libraries.sh" BUILD_FILE="$work/$number/build.gradle" JOIN_MUTATION="$work/$number/JoinMutation.java" RUN_SUMMARY="$work/$number/RunSummary.java" \
    LOCAL_ENVIRONMENT="$work/$number/local-environment.sh" COMPOSE="$work/$number/docker-compose.yml" \
    TAKE_LOGS="$work/$number/take-logs.sh" SEND_LOGS="$work/$number/send-logs.sh" WRITE_TO_TEAMS="$work/$number/write-to-teams.sh" \
    WORKFLOW="$work/$number/checks.yml" LOGS_WORKFLOW="$work/$number/send-logs.yml" RETURN_WORKFLOW="$work/$number/return.yml" \
    EARLIER_IMAGE="$work/$number/earlier-image.sh" \
    bats --abort --formatter tap "${run_files[@]}" 2>&1) || true
  # Only a failed comparison outside setup is a catch; any other failure leaves the copy not checked. A test that WireMock has not answered says so itself (helpers.bash).
  failed=$(grep '^not ok ' <<< "$out" | grep -m 1 -v -e 'bats-gather-tests$' -e 'setup_file failed' -e 'teardown_file failed' || true)
  if ! grep -q "^# (from function \`_*\(assert[a-z_]*\|refute[a-z_]*\|fail\|check_fake_commands\)' in " <<< "$out"; then failed=''; fi
  if grep -q -e "from function \`setup' in " -e '^# NOT PREPARED: ' <<< "$out"; then failed=''; fi
  # One failed test is enough, and bats stops at it. Without one the copy is checked only when every test that bats has announced at the start has passed.
  planned=$(sed -n 's/^1\.\.\([0-9][0-9]*\)$/\1/p' <<< "$out" | head -n 1)
  passed=$(grep -c '^ok ' <<< "$out" || true)
  if [[ -n "$failed" ]]; then
    ends "$number" caught
    echo "Broken copy '$name': caught. The first test that failed on it:"
    echo "  - ${failed#not ok * }"
  elif [[ -z "$planned" || "$planned" -eq 0 || "$passed" -ne "$planned" ]]; then
    ends "$number" unchecked
    echo "Broken copy '$name': NOT CHECKED, its tests broke off: $passed of ${planned:-an unknown number} passed, and none failed on the copy. The output of bats follows."
    echo "$out"
  else
    ends "$number" missed
    echo "Broken copy '$name': NOT CAUGHT, every test passed on it."
    echo "$out"
  fi
}

# The list of the copies.
# The shared rules for the answers of the registry.
rules=$(printf '%s\n' "$tests/registry.bats" "$tests/find-image.bats" "$tests/publish-image.bats" "$tests/choose-image.bats" "$tests/move-develop-tag.bats")
breaks "the old wide rule for a missing image" registry.sh "$rules" \
  'grep -q -i -x -F -e "ERROR: $reference: not found" "$log"' \
  "grep -q -i -e ': not found' -e 'manifest unknown' -e 'name unknown' \"\$log\""
breaks "another line is waited for instead of the real answer 404 of docker buildx" registry.sh "$tests/registry-answers.bats" \
  '"ERROR: $reference: not found"' '"ERROR: $reference: manifest unknown"'
breaks "an unclear answer is taken for the answer that there is no such tag" registry.sh "$rules" \
  'if says_missing "$reference" "$log"; then' 'if true; then'
breaks "the answer that there is no such tag is taken for an image" registry.sh "$rules" \
  'return 2' 'return 0'
breaks "a checksum of another form is used" registry.sh "$rules" \
  'if [[ ! "$digest" =~ ^sha256:[0-9a-f]{64}$ ]]; then' 'if false; then'
breaks "the start of the write is not marked in the step output" registry.sh "$rules" \
  'echo "attempt=$attempt" >> "$GITHUB_OUTPUT"' ':'
breaks "a failed write of the tag is passed over" registry.sh "$rules" \
  'if ! docker buildx imagetools create --prefer-index=false --tag "$reference" "$address"; then' \
  'if ! docker buildx imagetools create --prefer-index=false --tag "$reference" "$address" && false; then'
breaks "the tag is read back from another tag after the write" registry.sh "$rules" \
  'digest=$(digest_of "$reference") || status=$?' 'digest=$(digest_of "${reference%:*}:latest") || status=$?'
breaks "a tag shown without a checksum after the write is taken for a failed read" registry.sh "$rules" \
  'if [[ "$status" -eq 3 ]]; then' 'if false; then'
breaks "a failed read after the write is taken for a tag on another image" registry.sh "$rules" \
  'elif [[ "$status" -ne 0 ]]; then' 'elif false; then'
breaks "the tag is not compared with the checksum after the write" registry.sh "$rules" \
  'if [[ "${address%@*}@$digest" != "$address" ]]; then' 'if false; then'
# The lookup before a push.
breaks "two questions instead of three" find-image.sh "$tests/find-image.bats" \
  'for attempt in 1 2 3; do' 'for attempt in 1 2; do'
breaks "a refusal is taken for a missing image" find-image.sh "$tests/find-image.bats"$'\n'"$tests/registry-answers.bats" \
  'refused=$((refused + 1)); fi' 'echo "found=false" >> "$GITHUB_OUTPUT"; exit 0; fi'
breaks "no pause between the questions" find-image.sh "$tests/find-image.bats" \
  'sleep 30' 'sleep 0'
# The step that publishes the image.
breaks "a push without an answer of the lookup" publish-image.sh "$tests/publish-image.bats" \
  'elif [[ "$FOUND" != false ]]; then' 'elif false; then'
breaks "a version on a missing image is loaded and pushed" publish-image.sh "$tests/publish-image.bats" \
  'elif [[ "$GITHUB_REF_TYPE" = tag ]]; then' 'elif false; then'
breaks "the start of the push is not marked in the step output" publish-image.sh "$tests/publish-image.bats" \
  'echo "attempt=$GITHUB_SHA" >> "$GITHUB_OUTPUT"' ':'
breaks "a failed push is passed over" publish-image.sh "$tests/publish-image.bats" \
  'if ! docker push "$IMAGE:$GITHUB_SHA"; then' 'if ! docker push "$IMAGE:$GITHUB_SHA" && false; then'
breaks "the checksum is read from another image than the one of the commit" publish-image.sh "$tests/publish-image.bats" \
  'digest_of "$IMAGE:$GITHUB_SHA"' 'digest_of "$IMAGE:latest"'
# The step that chooses the image to deploy.
breaks "the commit of the run is deployed instead of the newest commit with an image" choose-image.sh "$tests/choose-image.bats" \
  'done <<< "$history"' 'done <<< "$GITHUB_SHA"'
breaks "the commits of merged branches are walked too" choose-image.sh "$tests/choose-image.bats" \
  'git rev-list --first-parent --max-count=' 'git rev-list --max-count='
breaks "a failed fetch of develop is passed over" choose-image.sh "$tests/choose-image.bats" \
  'git fetch --quiet --no-tags --depth="$limit" origin refs/heads/develop' 'git fetch --quiet --no-tags --depth="$limit" origin refs/heads/develop || true'
breaks "a line that is not a commit is asked about" choose-image.sh "$tests/choose-image.bats" \
  'if [[ ! "$commit" =~ ^[0-9a-f]{40}$ ]]; then' 'if false; then'
breaks "a refusal on the way is taken for a commit without an image" choose-image.sh "$tests/choose-image.bats" \
  'if ! GITHUB_SHA="$commit" GITHUB_OUTPUT="$answer" bash "$lookup"; then' 'if ! GITHUB_SHA="$commit" GITHUB_OUTPUT="$answer" bash "$lookup" && false; then'
breaks "the checksum is read from another image than the chosen one" choose-image.sh "$tests/choose-image.bats" \
  'digest_of "$IMAGE:$target"' 'digest_of "$IMAGE:latest"'
# The step that deploys the image on Render.
breaks "a service on another commit is taken for the new version" deploy.sh "$tests/deploy.bats" \
  'names_commit "$seconds" || return 1' 'json_of /actuator/info "$seconds" 200 > /dev/null || return 1'
breaks "any status of the readiness check counts as UP" deploy.sh "$tests/deploy.bats" \
  $'  jq -e \'.status == "UP"\'' $'  jq -e \'.status\''
breaks "an HTTP error of the server counts as an answer" deploy.sh "$tests/deploy.bats" \
  '[[ " $3 " == *" $code "* ]] || return 1' ':'
breaks "an answer of the server with text after the JSON counts" deploy.sh "$tests/deploy.bats" \
  'one_object <<< "$body" || return 1' ':'
breaks "a cut transfer of an answer of the server counts" deploy.sh "$tests/deploy.bats" \
  $'"$SERVICE$1" | tr \'\\000\' \'\\001\') || return 1' $'"$SERVICE$1" | tr \'\\000\' \'\\001\') || true'
breaks "a question to the server may run past the end of the 20 minutes" deploy.sh "$tests/deploy.bats" \
  'echo $((left < ask_seconds ? left : ask_seconds))' 'echo "$ask_seconds"'
breaks "a question to the server starts after the end of the 20 minutes" deploy.sh "$tests/deploy.bats" \
  '((left > 0)) || return 1' ':'
breaks "the last pause does not end with the 20 minutes" deploy.sh "$tests/deploy.bats" \
  'sleep $((left < pause ? left : pause))' 'sleep "$pause"'
breaks "an answer that ends after the 20 minutes counts" deploy.sh "$tests/deploy.bats" \
  'if ((waited > wait_seconds)); then' 'if false; then'
breaks "an answer that ends exactly at the end of the 20 minutes does not count" deploy.sh "$tests/deploy.bats" \
  'if ((waited > wait_seconds)); then' 'if ((waited >= wait_seconds)); then'
breaks "a service that runs the chosen commit is deployed again" deploy.sh "$tests/deploy.bats" \
  '&& names_commit "$ask_seconds"; then' '&& false; then'
breaks "the deploy address is not checked by its form" deploy.sh "$tests/deploy.bats" \
  'if [[ ! "${DEPLOY_HOOK:-}" =~' 'if false && [[ ! "${DEPLOY_HOOK:-}" =~'
breaks "the image is named by its tag instead of its checksum" deploy.sh "$tests/deploy.bats" \
  '--arg value "$address"' '--arg value "$IMAGE:develop"'
breaks "a refusal of Render is passed over" deploy.sh "$tests/deploy.bats" \
  'if [[ "$status" -ne 0 || ! "$code" =~ ^2[0-9][0-9]$ ]]; then' 'if false; then'
breaks "the step waits 10 minutes instead of 20" deploy.sh "$tests/deploy.bats" \
  'wait_seconds=1200' 'wait_seconds=600'
breaks "the wait grows to 30 minutes and the time limit of the job stays" deploy.sh "$tests/deploy.bats" \
  'wait_seconds=1200' 'wait_seconds=1800'
breaks "the retries of the request to Render have no time limit" deploy.sh "$tests/deploy.bats" \
  '--retry-max-time "$retry_seconds" ' ''
breaks "the 20 minutes count from before the retries of the request" deploy.sh "$tests/deploy.bats" \
  'start=$(date +%s)' 'start=$(($(date +%s) - 330))'
breaks "the step pauses 15 seconds instead of 30" deploy.sh "$tests/deploy.bats" \
  'pause=30' 'pause=15'
breaks "the deploy address goes to the log" deploy.sh "$tests/deploy.bats" \
  'echo "Render accepted the deployment of $address${id:+ as $id}."' 'echo "Render accepted the deployment of $address at $DEPLOY_HOOK."'
breaks "an unhealthy server stops the deployment" deploy.sh "$tests/deploy.bats" \
  'echo "health=${health:-unknown}" >> "$GITHUB_OUTPUT"' 'echo "health=${health:-unknown}" >> "$GITHUB_OUTPUT"; [[ "$health" = UP ]]'
breaks "a missing image to deploy is not noticed" deploy.sh "$tests/deploy.bats" \
  'if [[ ! "$commit" =~ ^[0-9a-f]{40}$ || ! "$address" =~ ^"$IMAGE"@sha256:[0-9a-f]{64}$ ]]; then' 'if false; then'
# The step that sets the tag develop.
breaks "an unclear answer about the tag develop is taken for no tag" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'elif [[ "$status" -eq 2 ]]; then' 'elif true; then'
breaks "a tag that already names the image is written again" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'if [[ "$before" = "$address" ]]; then' 'if false; then'
breaks "the tag is set on the image before instead of the deployed one" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'write_tag "$IMAGE:develop" "$address"' 'write_tag "$IMAGE:develop" "${before:-$address}"'
breaks "a missing deployed image is not noticed" move-develop-tag.sh "$tests/move-develop-tag.bats" \
  'if [[ ! "$commit" =~ ^[0-9a-f]{40}$ || ! "$address" =~ ^"$IMAGE"@sha256:[0-9a-f]{64}$ ]]; then' 'if false; then'
# The choice of the jobs.
breaks "the names are read without -z" changed-files.sh "$tests/changed-files.bats" \
  'git diff --no-renames --name-only -z "$range"' 'git diff --no-renames --name-only "$range"'
breaks "a moved file is listed by its new name only" changed-files.sh "$tests/changed-files.bats" \
  'git diff --no-renames --name-only' 'git diff --name-only'
breaks "a pull request is compared with the head of the target branch" changed-files.sh "$tests/changed-files.bats" \
  'range="$REQUEST_BASE...$REQUEST_HEAD"' 'range="$REQUEST_BASE..$REQUEST_HEAD"'
breaks "the ending .MD in upper case counts as .md" changed-files.sh "$tests/changed-files.bats" \
  'if [[ "$path" != *.md ]]; then' 'if [[ "${path,,}" != *.md ]]; then'
breaks "a commit without changed files counts as only .md files" changed-files.sh "$tests/changed-files.bats" \
  'if [[ "$all" -eq 0 ]]; then' 'if false; then'
breaks "a tag is compared like a branch" changed-files.sh "$tests/changed-files.bats" \
  'if [[ "$GITHUB_REF_TYPE" != branch ]]; then' 'if false; then'
breaks "a new branch is not told apart" changed-files.sh "$tests/changed-files.bats" \
  'if [[ "$PUSH_BEFORE" =~ ^0+$ ]]; then' 'if false; then'
breaks "a commit missing from the history is not noticed" changed-files.sh "$tests/changed-files.bats" \
  'if ! git cat-file -e "$from^{commit}" 2> /dev/null; then' 'if false; then'
breaks "a failure of git is passed over" changed-files.sh "$tests/changed-files.bats" \
  'if ! git diff --no-renames --name-only -z "$range" > "$list"; then' \
  'if ! git diff --no-renames --name-only -z "$range" > "$list" && false; then'
breaks "the names are printed as they are" changed-files.sh "$tests/changed-files.bats" \
  "printf '  %q\n' \"\$path\"" "printf '  %s\n' \"\$path\""
# The rule of All checks.
breaks "the rule for only .md files is used without the decision" all-checks.sh "$tests/all-checks.bats" \
  ' = true ]]; then' ' != none ]]; then'
breaks "a job that ran although only .md files changed is accepted" all-checks.sh "$tests/all-checks.bats" \
  '.value.result == "skipped")' '.value.result != "failure")'
breaks "the job Changed files need not be green" all-checks.sh "$tests/all-checks.bats" \
  '.changes.result == "success" and ' ''
breaks "a skipped job is accepted in a full run" all-checks.sh "$tests/all-checks.bats" \
  "rule='all(.[]; .result == \"success\")'" "rule='all(.[]; .result == \"success\" or .result == \"skipped\")'"
breaks "results without the job Changed files are accepted" all-checks.sh "$tests/all-checks.bats" \
  "if ! jq -e 'has(\"changes\")' <<< \"\$RESULTS\" > /dev/null; then" 'if false; then'

# The new issues of a pull request.
breaks "new issues do not fail the pull request" new-issues.sh "$tests/new-issues.bats" \
  'if [[ "$issues" -gt 0 ]]; then exit 1; fi' ''
breaks "a pull request that the service does not know passes" new-issues.sh "$tests/new-issues.bats" \
  '.pullRequest == $number and' ''
breaks "the failure of a request is passed over" new-issues.sh "$tests/new-issues.bats" \
  $'"$service$1" | tr \'\\000\' \'\\001\')' $'"$service$1" | tr \'\\000\' \'\\001\' || true)'
breaks "two JSON objects count as one answer" new-issues.sh "$tests/new-issues.bats" \
  "'length == 1 and" "'length >= 1 and"
breaks "a refusal is not asked for again" new-issues.sh "$tests/new-issues.bats" \
  'for try in 1 2 3 4 5; do' 'for try in 1; do'
breaks "a missing number of the new issues is taken for none" new-issues.sh "$tests/new-issues.bats" \
  'then \"none\" else' 'then \"0\" else'
breaks "a number of another form is taken" new-issues.sh "$tests/new-issues.bats" \
  '^(0|[1-9][0-9]{0,8})$' '^[0-9]+$'
breaks "a number that the service did not give is passed over" new-issues.sh "$tests/new-issues.bats" \
  'else missing+=("$1"); fi' 'fi'
breaks "a refused list is passed over" new-issues.sh "$tests/new-issues.bats" \
  'missing+=("the list of the issues")' ':'
breaks "only the last number is counted" new-issues.sh "$tests/new-issues.bats" \
  'if [[ "$number" -gt "$issues" ]]; then' 'if true; then'
breaks "only the first number of the list is read" new-issues.sh "$tests/new-issues.bats" \
  "'.paging?.total?, .total?'" "'.paging?.total? // .total?'"
breaks "the issues of the list are not counted" new-issues.sh "$tests/new-issues.bats" \
  'take_number "the issues of the list" "$found"' ':'
breaks "a message of an issue can give a command to the runner" new-issues.sh "$tests/new-issues.bats" \
  '| gsub("##\\["; "## [")' ''
breaks "the runs of one pull request are analysed at the same time" checks.yml "$tests/workflow.bats" \
  'group: tests-${{ github.event.pull_request.number || github.run_id }}' 'group: tests-${{ github.run_id }}'
breaks "the analysis does not wait for its verdict" checks.yml "$tests/workflow.bats" \
  "-Dsonar.qualitygate.wait=\${{ github.event_name == 'pull_request' }}" '-Dsonar.qualitygate.wait=false'
breaks "the analysis is switched off in the workflow" checks.yml "$tests/workflow.bats" \
  "if: \${{ (github.event_name == 'pull_request' && github.base_ref" "if: \${{ false && (github.event_name == 'pull_request' && github.base_ref"
breaks "the mutation tests are switched off" checks.yml "$tests/workflow.bats" \
  '        run: ./gradlew pitest' '        if: false
        run: ./gradlew pitest'
breaks "a pipe hides the failure of the mutation tests" checks.yml "$tests/workflow.bats" \
  '-PmutationThreads=4' '-PmutationThreads=4 | tee pitest.log'
breaks "an image that does not stop passes as started" checks.yml "$tests/workflow.bats" \
  '[ "$code" = timeout ] || [ "$code" = 0 ]' '[ "$code" = timeout ] && [ "$code" = 0 ]'
breaks "the answer of the lookup does not reach the push" checks.yml "$tests/workflow.bats" \
  $'          TOKEN: ${{ secrets.GITHUB_TOKEN }}\n          FOUND: ${{ steps.lookup.outputs.found }}\n' $'          TOKEN: ${{ secrets.GITHUB_TOKEN }}\n'
breaks "the refusal of All checks is hidden" checks.yml "$tests/workflow.bats" \
  'run: bash .github/scripts/all-checks.sh' 'run: bash .github/scripts/all-checks.sh || true'
breaks "the refusal of both registries is hidden in the workflow" checks.yml "$tests/workflow.bats" \
  'TestDatabase.java | xargs bash .github/scripts/pull-images.sh' 'TestDatabase.java | xargs bash .github/scripts/pull-images.sh || true'
breaks "All checks does not wait for the tests" checks.yml "$tests/workflow.bats" \
  'needs: [changes, style, build, tests,' 'needs: [changes, style, build,'
breaks "the check of the new issues is switched off in the workflow" checks.yml "$tests/workflow.bats" \
  "if: \${{ !cancelled() && github.event_name == 'pull_request' &&" "if: \${{ false && !cancelled() && github.event_name == 'pull_request' &&"
breaks "the summary does not say that the analysis is an older one" RunSummary.java "$tests/run-summary.bats" \
  'String whose = SUCCESS.equals(System.getenv("ANALYSIS")) ? "" :' 'String whose = true ? "" :'
breaks "a check of the new issues that did not run counts as none" RunSummary.java "$tests/run-summary.bats" \
  'case SUCCESS -> "none" + whose;' 'case SUCCESS, "skipped" -> "none" + whose;'
breaks "the summary does not say which part of the copies it counts" RunSummary.java "$tests/run-summary.bats" \
  '" in the part " + part' '""'
breaks "a part of the broken copies is given to no machine" checks.yml "$tests/workflow.bats" \
  'PARTS: 8' 'PARTS: 9'
breaks "two machines take the same part of the broken copies" checks.yml "$tests/workflow.bats" \
  'part: [1, 2, 3, 4, 5, 6, 7, 8]' 'part: [1, 2, 3, 4, 5, 6, 7, 7]'
# The parts of the mutation tests.
breaks "a part of the mutation tests is given to no machine" checks.yml "$tests/workflow.bats" \
  'part: [1, 2, 3]' 'part: [1, 2]'
breaks "the classes that no part of the mutation tests names are not checked" build.gradle "$tests/workflow.bats" \
  "			'io.github.samitovaekaterina.ilp.*'
" "			'io.github.samitovaekaterina.ilp.common.*'
"
breaks "build.gradle has more parts of the mutation tests than there are machines" build.gradle "$tests/workflow.bats" \
  "			'io.github.samitovaekaterina.ilp.materials.pdf.*'," "			'io.github.samitovaekaterina.ilp.materials.pdf.*',
			'io.github.samitovaekaterina.ilp.users.*',"
breaks "a class is left out of the parts of the mutation tests only" build.gradle "$tests/workflow.bats" \
  'shares.take(place))' "shares.take(place) + ['io.github.samitovaekaterina.ilp.materials.pdf.MeasuringParser'])"
breaks "some methods are left out of the mutation tests" build.gradle "$tests/workflow.bats" \
  '	outputs.dir(reportDir)
' "	outputs.dir(reportDir)
	args '--excludedMethods', 'read*'
"
breaks "a run of the mutation tests without a part takes the first part" build.gradle "$tests/workflow.bats" \
  "gradleProperty('mutationPart').orElse('')" "gradleProperty('mutationPart').orElse('1/3')"
breaks "a part of the mutation tests checks the threshold by itself" build.gradle "$tests/workflow.bats" \
  "part.isEmpty() ? '80' : '0'" "'80'"
breaks "a run of all the mutation tests has no threshold" build.gradle "$tests/workflow.bats" \
  "part.isEmpty() ? '80' : '0'" "'0'"
breaks "the threshold of a run of all the mutation tests is rounded" build.gradle "$tests/workflow.bats" \
  "			'--thresholdPrecision', '6',
" ''
breaks "the report of one part is saved as the report of all of them" checks.yml "$tests/workflow.bats" \
  '          name: mutation-report
          path: build/reports/pitest
' '          name: mutation-report
          path: build/reports/pitest/mutation-part-1
'
breaks "a setting of an action is changed unseen" checks.yml "$tests/workflow.bats" \
  '            build/reports/dependency-license
            build/trivy
' '            build/reports/dependency-license
'
breaks "the joined report waits for fewer parts of the mutation tests than there are" checks.yml "$tests/workflow.bats" \
  'PARTS: 3' 'PARTS: 2'
breaks "All checks does not wait for the parts of the mutation tests" checks.yml "$tests/workflow.bats" \
  'tests, mutation-parts, mutation, libraries' 'tests, mutation, libraries'
breaks "the reports of the parts are joined also when one of them has failed" checks.yml "$tests/workflow.bats" \
  '    needs: mutation-parts
' '    needs: mutation-parts
    if: ${{ !cancelled() }}
'
breaks "a part of the mutation tests passes without a report" checks.yml "$tests/workflow.bats" \
  '          if-no-files-found: error
          overwrite: true
' '          overwrite: true
'
breaks "the reports of the parts are saved where the joined report does not look for them" checks.yml "$tests/workflow.bats" \
  'pattern: mutation-part-*' 'pattern: mutation-report-*'
breaks "a part of the mutation tests without a report is passed over" JoinMutation.java "$tests/join-mutation.bats" \
  'if (!found.contains(part) || !names(reports.resolve(part)).contains(REPORT)) {' 'if (false) {'
breaks "a part of the mutation tests that is not joined is left out without a word" JoinMutation.java "$tests/join-mutation.bats" \
  'if (!expected.contains(name)) {' 'if (false) {'
breaks "a report of the mutation tests may name other files" JoinMutation.java "$tests/join-mutation.bats" \
  '        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
' ''
breaks "a report of another kind is joined with those of the mutation tests" JoinMutation.java "$tests/join-mutation.bats" \
  'boolean known = root.getTagName().equals("mutations");' 'boolean known = true;'
breaks "an element that is not a mutant is counted as one" JoinMutation.java "$tests/join-mutation.bats" \
  'return element.getTagName().equals("mutation")' 'return true'
breaks "a mutant without a result is counted" JoinMutation.java "$tests/join-mutation.bats" \
  'element.getAttribute("detected").matches("true|false")' 'true'
breaks "a mutant without a class is counted" JoinMutation.java "$tests/join-mutation.bats" \
  '&& !mutatedClass(element).isBlank()' ''
breaks "a mutant with two classes is counted for the first of them" JoinMutation.java "$tests/join-mutation.bats" \
  'names.size() == 1' 'names.size() > 0'
breaks "the class of a mutant is taken from another element" JoinMutation.java "$tests/join-mutation.bats" \
  '&& names.getFirst().getParentNode() == mutant' ''
breaks "the class of a mutant may have other elements in its name" JoinMutation.java "$tests/join-mutation.bats" \
  '&& names.getFirst().getElementsByTagName("*").getLength() == 0' ''
breaks "the spaces around the class of a mutant make it another class" JoinMutation.java "$tests/join-mutation.bats" \
  '.getTextContent().strip()' '.getTextContent()'
breaks "a mutant inside another one is not counted" JoinMutation.java "$tests/join-mutation.bats" \
  '&& inside.stream().noneMatch(inner -> inner.getTagName().equals("mutation"))' ''
breaks "a mutant with a prefix is not counted" JoinMutation.java "$tests/join-mutation.bats" \
  'return element.getTagName().contains(":")' 'return false'
breaks "a second result of a mutant, with a prefix, is not looked at" JoinMutation.java "$tests/join-mutation.bats" \
  'values.item(number).getNodeName().contains(":")' 'false'
breaks "a text between the mutants is passed over" JoinMutation.java "$tests/join-mutation.bats" \
  'known &= node.getTextContent().isBlank();' 'known &= true;'
breaks "a report of the mutation tests without mutants is joined" JoinMutation.java "$tests/join-mutation.bats" \
  'if (!known || mutants.isEmpty()) {' 'if (!known) {'
breaks "a class in two parts of the mutation tests is counted twice" JoinMutation.java "$tests/join-mutation.bats" \
  'if (first != null && !first.equals(part)) {' 'if (false) {'
breaks "the threshold of the mutation tests is rounded" JoinMutation.java "$tests/join-mutation.bats" \
  'if (detected * 100 < (long) mutants.size() * THRESHOLD) {' 'if (Math.round(detected * 100.0 / mutants.size()) < THRESHOLD) {'
breaks "the threshold of the mutation tests is not passed at 80 %" JoinMutation.java "$tests/join-mutation.bats" \
  'if (detected * 100 < (long) mutants.size() * THRESHOLD) {' 'if (detected * 100 <= (long) mutants.size() * THRESHOLD) {'
breaks "a mutant that no test has detected counts as detected" JoinMutation.java "$tests/join-mutation.bats" \
  'return mutant.getAttribute("detected").equals("true");' 'return true;'
breaks "a mutant whose test did not end in time counts as not detected" JoinMutation.java "$tests/join-mutation.bats" \
  'return mutant.getAttribute("detected").equals("true");' 'return mutant.getAttribute("status").equals("KILLED");'
breaks "the report of one part lies next to the joined one" JoinMutation.java "$tests/join-mutation.bats" \
  '} else if (!file.equals(from.resolve(REPORT))) {' '} else {'
breaks "a result below the threshold leaves no report" JoinMutation.java "$tests/join-mutation.bats" \
  '            write(mutants, parts, reports, joined);
            long detected = mutants.stream().filter(JoinMutation::detected).count();
' '            long detected = mutants.stream().filter(JoinMutation::detected).count();
            if (detected * 100 >= (long) mutants.size() * THRESHOLD) write(mutants, parts, reports, joined);
'
breaks "the result of an earlier start stays when there is no new one" JoinMutation.java "$tests/join-mutation.bats" \
  '            removeEarlierResult(joined);
            List<String> parts = parts(System.getenv("PARTS"), reports);
            List<Element> mutants = mutants(parts, reports);
' '            List<String> parts = parts(System.getenv("PARTS"), reports);
            List<Element> mutants = mutants(parts, reports);
            removeEarlierResult(joined);
'
breaks "the report of an earlier start stops the next one" JoinMutation.java "$tests/join-mutation.bats" \
  'Files.deleteIfExists(joined.resolve(REPORT));' ''
breaks "the pages of an earlier start stop the next one" JoinMutation.java "$tests/join-mutation.bats" \
  'if (name.matches("mutation-part-\\d+")) {' 'if (false) {'
breaks "files of others next to the result are removed" JoinMutation.java "$tests/join-mutation.bats" \
  'if (name.matches("mutation-part-\\d+")) {' 'if (true) {'
breaks "the reports of the parts are removed before they are read" JoinMutation.java "$tests/join-mutation.bats" \
  'if (joined.toAbsolutePath().normalize().startsWith(reports.toAbsolutePath().normalize())) {' 'if (false) {'
breaks "the report is written to the folder as an address names it" JoinMutation.java "$tests/join-mutation.bats" \
  'Files.newOutputStream(unfinished)' 'Files.newOutputStream(Path.of(unfinished.toUri().getRawPath()))'
breaks "an unfinished report has the name of the report" JoinMutation.java "$tests/join-mutation.bats" \
  'joined.resolve(REPORT + ".unfinished")' 'joined.resolve(REPORT)'
breaks "the number of the parts of the mutation tests may be missing" JoinMutation.java "$tests/join-mutation.bats" \
  'if (number == null || !number.matches("[1-9]\\d?")) {' 'if (number == null) {'
# The images from the second registry.
breaks "the second registry is not asked" pull-images.sh "$tests/pull-images.bats" \
  'if ! docker pull --quiet "$second/$image"; then' 'if true; then'
breaks "the image from the second registry keeps its long name" pull-images.sh "$tests/pull-images.bats" \
  'docker tag "$second/$image" "$image"' ':'
breaks "a refusal of both registries passes" pull-images.sh "$tests/pull-images.bats" \
  'if ! docker pull --quiet "$second/$image"; then' 'if ! docker pull --quiet "$second/$image" && false; then'
breaks "an empty list of images passes" pull-images.sh "$tests/pull-images.bats" \
  'if [[ $# -eq 0 ]]; then' 'if false; then'
breaks "an image that is not official is taken" pull-images.sh "$tests/pull-images.bats" \
  'if [[ ! "$image" =~' 'if false && [[ ! "$image" =~'
breaks "only the first image is taken" pull-images.sh "$tests/pull-images.bats" \
  '    continue' '    exit 0'
breaks "the log tells of a success before the image is there" pull-images.sh "$tests/pull-images.bats" \
  '$second is asked for it."' 'it is taken from $second."'
breaks "the step that takes the image of PostgreSQL has another name" checks.yml "$tests/workflow.bats" \
  '      - name: Take the image of PostgreSQL' '      - name: Take an image'
# The critical vulnerabilities.
breaks "only the names of the first part of the report are read" critical-libraries.sh "$tests/critical-libraries.bats" \
  "names=\$(jq -r '.Results[]?" "names=\$(jq -r '.Results[0]?"
breaks "only the libraries of the first part of the report are counted" critical-libraries.sh "$tests/critical-libraries.bats" \
  "libraries=\$(jq '[.Results[]?" "libraries=\$(jq '[.Results[0]?"
breaks "vulnerabilities of another level are read" checks.yml "$tests/workflow.bats" \
  '--severity CRITICAL' '--severity HIGH'
breaks "the summary does not get the names of the vulnerabilities" checks.yml "$tests/workflow.bats" \
  '          VULNERABILITIES: ${{ steps.trivy.outputs.names }}' ''
breaks "only the vulnerabilities of the first part of the report are counted" critical-libraries.sh "$tests/critical-libraries.bats" \
  "critical=\$(jq '[.Results[]?" "critical=\$(jq '[.Results[0]?"
breaks "a critical vulnerability passes" critical-libraries.sh "$tests/critical-libraries.bats" \
  'if [[ "$critical" -gt 0 ]]; then exit 1; fi' ''
breaks "a report without the libraries passes" critical-libraries.sh "$tests/critical-libraries.bats" \
  'if [[ "$libraries" -lt 50 ]]; then' 'if false; then'
breaks "the vulnerabilities are not named" critical-libraries.sh "$tests/critical-libraries.bats" \
  'if [[ -n "$names" ]]; then' 'names=""; if false; then'

# The logs of a run for the separate storage.
breaks "a log that GitHub does not give passes" take-logs.sh "$tests/pipeline-logs.bats" \
  'if [[ "${#wanted[@]}" -gt 0 || "$taken" -eq 0 ]]; then exit 1; fi' 'if [[ "$taken" -eq 0 ]]; then exit 1; fi'
breaks "a run without a single log passes" take-logs.sh "$tests/pipeline-logs.bats" \
  'if [[ "${#wanted[@]}" -gt 0 || "$taken" -eq 0 ]]; then exit 1; fi' 'if [[ "${#wanted[@]}" -gt 0 ]]; then exit 1; fi'
# The check of the list of the jobs, once with the tests of the logs and once with those of the messages.
breaks "a list of the jobs that is cut is taken as whole for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  'elif .[0].total_count != (.[0].jobs | length) then' 'elif false then'
breaks "the jobs of another run are taken for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '.run_id != ($run | tonumber)' 'false'
breaks "the jobs of another commit are taken for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '.head_sha != $commit' 'false'
breaks "only the beginning of the commit is compared for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '.head_sha != $commit' '(.head_sha | tostring)[0:7] != $commit[0:7]'
breaks "the commit of develop is taken for the one of the run for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '--arg commit "$COMMIT"' '--arg commit "$GITHUB_SHA"'
breaks "the jobs of a later attempt are taken for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  ' or .run_attempt > $attempt' ''
breaks "a job that was not repeated stops the list for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '.run_attempt > $attempt' '.run_attempt != $attempt'
breaks "only the first job is checked for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  'to_entries[])' 'to_entries[0:1][])'
breaks "two jobs may have one number for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  ' or ($ids | index($value.id)) < $key' ''
breaks "numbers with a part after the point are taken for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  ' and . == floor' ''
breaks "a number below one is taken for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  ' and . >= 1' ''
breaks "a job that has not ended is taken with an outcome for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  ' or .status != "completed") then' ') then'
breaks "a job without its state is taken for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '.status | status_of_github | not' 'false'
breaks "any word is taken for the state of a job for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '.status | status_of_github | not' '(.status | type) != "string"'
breaks "any word is taken for the outcome of a job for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '(.conclusion | outcome_of_github | not)' '(.conclusion | type) != "string"'
breaks "a job that was cancelled stops the list for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '"failure", "cancelled", "skipped"' '"failure", "skipped"'
breaks "a job with a rare outcome of GitHub stops the list for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '"timed_out", "neutral", "action_required"' '"timed_out"'
breaks "a job with a rare state of GitHub stops the list for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '"requested", "waiting", "pending", ' '"waiting", '
breaks "a job whose steps cannot be read is taken for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '(.steps | type) != "array" or ' ''
breaks "a job that succeeded without a step is taken for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  ' or (.steps == [] and .conclusion == "success")' ''
breaks "a skipped job without steps stops the list for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '.conclusion == "success") then "steps"' '(.conclusion == "success" or .conclusion == "skipped")) then "steps"'
breaks "two lists of the jobs are taken for one for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  'length != 1 or ' ''
breaks "a job without a name is taken for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '(.name | type) != "string" or .name == ""' 'false'
breaks "a list of the jobs that is cut is taken as whole for the message" job-list.sh "$tests/teams-message.bats" \
  'elif .[0].total_count != (.[0].jobs | length) then' 'elif false then'
breaks "the jobs of another run are taken for the message" job-list.sh "$tests/teams-message.bats" \
  '.run_id != ($run | tonumber)' 'false'
breaks "the jobs of another commit are taken for the message" job-list.sh "$tests/teams-message.bats" \
  '.head_sha != $commit' 'false'
breaks "only the beginning of the commit is compared for the message" job-list.sh "$tests/teams-message.bats" \
  '.head_sha != $commit' '(.head_sha | tostring)[0:7] != $commit[0:7]'
breaks "the commit of develop is taken for the one of the run for the message" job-list.sh "$tests/teams-message.bats" \
  '--arg commit "$COMMIT"' '--arg commit "$GITHUB_SHA"'
breaks "the jobs of a later attempt are taken for the message" job-list.sh "$tests/teams-message.bats" \
  ' or .run_attempt > $attempt' ''
breaks "a job that was not repeated stops the list for the message" job-list.sh "$tests/teams-message.bats" \
  '.run_attempt > $attempt' '.run_attempt != $attempt'
breaks "only the first job is checked for the message" job-list.sh "$tests/teams-message.bats" \
  'to_entries[])' 'to_entries[0:1][])'
breaks "two jobs may have one number for the message" job-list.sh "$tests/teams-message.bats" \
  ' or ($ids | index($value.id)) < $key' ''
breaks "numbers with a part after the point are taken for the message" job-list.sh "$tests/teams-message.bats" \
  ' and . == floor' ''
breaks "a number below one is taken for the message" job-list.sh "$tests/teams-message.bats" \
  ' and . >= 1' ''
breaks "a job that has not ended is taken with an outcome for the message" job-list.sh "$tests/teams-message.bats" \
  ' or .status != "completed") then' ') then'
breaks "a job without its state is taken for the message" job-list.sh "$tests/teams-message.bats" \
  '.status | status_of_github | not' 'false'
breaks "any word is taken for the state of a job for the message" job-list.sh "$tests/teams-message.bats" \
  '.status | status_of_github | not' '(.status | type) != "string"'
breaks "any word is taken for the outcome of a job for the message" job-list.sh "$tests/teams-message.bats" \
  '(.conclusion | outcome_of_github | not)' '(.conclusion | type) != "string"'
breaks "a job whose steps cannot be read is taken for the message" job-list.sh "$tests/teams-message.bats" \
  '(.steps | type) != "array" or ' ''
breaks "a job that succeeded without a step is taken for the message" job-list.sh "$tests/teams-message.bats" \
  ' or (.steps == [] and .conclusion == "success")' ''
breaks "a skipped job without steps stops the list for the message" job-list.sh "$tests/teams-message.bats" \
  '.conclusion == "success") then "steps"' '(.conclusion == "success" or .conclusion == "skipped")) then "steps"'
breaks "two lists of the jobs are taken for one for the message" job-list.sh "$tests/teams-message.bats" \
  'length != 1 or ' ''
breaks "a job without a name is taken for the message" job-list.sh "$tests/teams-message.bats" \
  '(.name | type) != "string" or .name == ""' 'false'
breaks "a refused list does not say which job is wrong" job-list.sh "$tests/pipeline-logs.bats" \
  'in place \($key + 1)' 'in place \($key)'
breaks "a log whose transfer broke off is taken" take-logs.sh "$tests/pipeline-logs.bats" \
  '--output "$2" "$1")' '--output "$2" "$1" || true)'
breaks "only ten jobs are asked for the logs" take-logs.sh "$tests/pipeline-logs.bats" \
  'per_page=100' 'per_page=10'
breaks "a list that is refused is left to the next step" take-logs.sh "$tests/pipeline-logs.bats" \
  '  rm -f "$FOLDER/jobs.json"' '  :'
breaks "the time that is over is called a refusal of the storage" send-logs.sh "$tests/pipeline-logs.bats" \
  'if ((left <= 0)); then' 'if false; then'
breaks "the logs that may have come are said to be refused" send-logs.sh "$tests/pipeline-logs.bats" \
  'did not confirm that it took the logs' 'did not take the logs'
breaks "the storage gets the name of a file and not the logs" send-logs.sh "$tests/pipeline-logs.bats" \
  '--data-binary "@$work/body"' '--data-binary "$work/body"'
breaks "the beginning of a log that was not given stays" take-logs.sh "$tests/pipeline-logs.bats" \
  '  rm -f "$2"' '  :'
breaks "a skipped job is asked for its log" take-logs.sh "$tests/pipeline-logs.bats" \
  'select(.conclusion != "skipped" and (.steps' 'select(true and (.steps'
breaks "a job that never started is asked for its log" take-logs.sh "$tests/pipeline-logs.bats" \
  '(.steps != [] or .conclusion == null)' 'true'
breaks "a job that has not ended is left out without a word" take-logs.sh "$tests/pipeline-logs.bats" \
  '(.steps != [] or .conclusion == null)' '.steps != []'
breaks "a job that has not ended is said to have ended" take-logs.sh "$tests/pipeline-logs.bats" \
  ' and .conclusion != null)' ')'
breaks "the name of a job can begin a line of the log" take-logs.sh "$tests/pipeline-logs.bats" \
  ' | gsub("[[:cntrl:]]"; " ")' ''
breaks "a job that ended before its first step is not named" take-logs.sh "$tests/pipeline-logs.bats" \
  'select(.steps == [] and' 'select(false and'
breaks "a late log is asked for only once" take-logs.sh "$tests/pipeline-logs.bats" \
  'if (($1 >= 6 ||' 'if (($1 >= 1 ||'
breaks "the logs go one job after another, not by the time" send-logs.sh "$tests/pipeline-logs.bats" \
  'LC_ALL=C sort -s -t $' "LC_ALL=C sort -s -k 2,2 -t \$"
breaks "lines of one moment get one time" send-logs.sh "$tests/pipeline-logs.bats" \
  '      if (second < before || (second == before && part <= last)) { second = before; part = last + 1 }' ''
breaks "the time loses its last digits" send-logs.sh "$tests/pipeline-logs.bats" \
  'substr($1, 11, 7) * 100' '0'
breaks "the end of a long line is lost without a word" send-logs.sh "$tests/pipeline-logs.bats" \
  ' + " [the rest of the line is cut]"' ''
breaks "only the first part of the logs is sent" send-logs.sh "$tests/pipeline-logs.bats" \
  '  sent=$((sent + lines))' '  sent=$((sent + lines)); break'
breaks "a refusal of the storage counts as sent" send-logs.sh "$tests/pipeline-logs.bats" \
  '|| [[ "$code" != 204 ]]; then' '|| false; then'
breaks "a log without any time is lost without a word" send-logs.sh "$tests/pipeline-logs.bats" \
  'if [[ "$lost" -gt 0 ]]; then exit 1; fi' ''
breaks "a log without any text is lost without a word" send-logs.sh "$tests/pipeline-logs.bats" \
  'if [[ ! -s "$work/one" ]]; then' 'if false; then'
breaks "a try has no end when the time is over" take-logs.sh "$tests/pipeline-logs.bats" \
  'if ((left > 0)) && code=$(curl' 'if code=$(curl'
breaks "the last try of the sending takes more than the time left" send-logs.sh "$tests/pipeline-logs.bats" \
  '--max-time $((left < try_seconds ? left : try_seconds))' '--max-time "$try_seconds"'
breaks "the first lines without a time are lost" send-logs.sh "$tests/pipeline-logs.bats" \
  'foreach inputs as $line ({time: $first};' 'foreach inputs as $line ({time: "1970-01-01T00:00:00.0000000Z"};'
breaks "the lines at the end of a second get one time" send-logs.sh "$tests/pipeline-logs.bats" \
  'if (part > 999999999) { second++; part = 0 }' 'if (part > 999999999) part = 999999999'
breaks "the sending has no end" send-logs.sh "$tests/pipeline-logs.bats" \
  'send_seconds=540' 'send_seconds=5400'
breaks "a log that hangs takes the time of the sending" take-logs.sh "$tests/pipeline-logs.bats" \
  '--max-time $((left < try_seconds ? left : try_seconds))' '--max-time "$try_seconds"'
breaks "the parts go without a pause" send-logs.sh "$tests/pipeline-logs.bats" \
  'then sleep 1; fi' 'then :; fi'
breaks "the logs go to any address" send-logs.sh "$tests/pipeline-logs.bats" \
  '^https://([a-z0-9-]+\.)+grafana\.net$' '^https://.+grafana\.net$'
breaks "the storage gets no key" send-logs.sh "$tests/pipeline-logs.bats" \
  '--user "$LOGS_USER:$LOGS_KEY" ' ''
breaks "GitHub gets no key" take-logs.sh "$tests/pipeline-logs.bats" \
  '--header "Authorization: Bearer $GITHUB_KEY" ' ''
breaks "the address of the log itself is not followed" take-logs.sh "$tests/pipeline-logs.bats" \
  ' --location' ''
breaks "an empty log is taken for a log" take-logs.sh "$tests/pipeline-logs.bats" \
  ' && -s "$2" ]]' ' ]]'
breaks "a part of a log counts as the log" take-logs.sh "$tests/pipeline-logs.bats" \
  '"$code" = 200 && ' ''
breaks "every job is said to have succeeded" send-logs.sh "$tests/pipeline-logs.bats" \
  'about: {job_name: $name, conclusion: $conclusion' 'about: {job_name: $name, conclusion: "success"'
breaks "the scripts of the finished run stand next to the key" send-logs.yml "$tests/pipeline-logs.bats" \
  $'next to the key.\n          repository: samitova-ekaterina/ilp-backend\n' \
  $'next to the key.\n          repository: samitova-ekaterina/ilp-backend\n          ref: ${{ github.event.workflow_run.head_sha }}\n'
breaks "the scripts are looked for in the repository of the run" send-logs.yml "$tests/pipeline-logs.bats" \
  $'next to the key.\n          repository: samitova-ekaterina/ilp-backend\n' $'next to the key.\n'
breaks "the front end cannot call the jobs" send-logs.yml "$tests/pipeline-logs.bats" \
  $'  workflow_call:\n    secrets:\n' $'  workflow_dispatch:\n    inputs:\n'
breaks "the script of the finished run stands next to the address of Teams" send-logs.yml "$tests/pipeline-logs.bats" \
  $'As above.\n          repository: samitova-ekaterina/ilp-backend\n' $'As above.\n          repository: samitova-ekaterina/ilp-backend\n          ref: ${{ github.event.workflow_run.head_sha }}\n'
breaks "the runs of the front end are said to deploy" send-logs.yml "$tests/pipeline-logs.bats" \
  "DEPLOYS: \${{ github.repository == 'samitova-ekaterina/ilp-backend' }}" 'DEPLOYS: ${{ true }}'
breaks "a failure of Teams holds back the deployment of the site" send-logs.yml "$tests/pipeline-logs.bats" \
  $'Write about the run to Teams\n        continue-on-error: ${{ github.repository != \'samitova-ekaterina/ilp-backend\' }}\n' $'Write about the run to Teams\n'
breaks "a failure of the storage leaves the job green in the back end too" send-logs.yml "$tests/pipeline-logs.bats" \
  $'id: take\n        continue-on-error: ${{ github.repository != \'samitova-ekaterina/ilp-backend\' }}\n' $'id: take\n        continue-on-error: true\n'
breaks "a message about the front end speaks of a deployment" write-to-teams.sh "$tests/teams-message.bats" \
  ' && "${DEPLOYS:-true}" != false' ''
breaks "a message about the back end does not speak of the deployment" write-to-teams.sh "$tests/teams-message.bats" \
  '"${DEPLOYS:-true}" != false' '"${DEPLOYS:-true}" = false'
breaks "any branch may read the key of the logs" send-logs.yml "$tests/pipeline-logs.bats" \
  $'      name: logs\n      deployment: false\n    env:' $'      name: other\n      deployment: false\n    env:'
breaks "any branch may read the address of Teams" send-logs.yml "$tests/pipeline-logs.bats" \
  $'      name: logs\n      deployment: false\n    steps:' $'      name: other\n      deployment: false\n    steps:'
breaks "every run goes to one stream" send-logs.sh "$tests/pipeline-logs.bats" \
  'run: $run, attempt: $attempt}, values' 'attempt: $attempt}, values'
breaks "the logs of a fork are sent" send-logs.yml "$tests/pipeline-logs.bats" \
  $'into its log.\n    if: ${{ github.event.workflow_run.head_repository.full_name == github.repository' $'into its log.\n    if: ${{ true'
breaks "a fork writes to Teams" send-logs.yml "$tests/pipeline-logs.bats" \
  $'Write to Teams\n    if: ${{ github.event.workflow_run.head_repository.full_name == github.repository' $'Write to Teams\n    if: ${{ true'
breaks "every step gets the key of the logs" send-logs.yml "$tests/pipeline-logs.bats" \
  $'\n      ATTEMPT: ${{ github.event.workflow_run.run_attempt }}' $'\n      LOGS_KEY: ${{ secrets.GRAFANA_LOGS_KEY }}'
breaks "every tag starts the checks" checks.yml "$tests/workflow.bats" \
  "    tags: ['v*']" "    tags: ['v*', '**']"
breaks "a version tag starts no checks" checks.yml "$tests/workflow.bats" \
  "    tags: ['v*']" ''
# The local environment.
breaks "the set takes an image from the registry instead of the one of this run" local-environment.sh "$tests/local-environment.bats" \
  ' --pull never' ''
breaks "the data of a developer is erased by the check" local-environment.sh "$tests/local-environment.bats" \
  'COMPOSE_PROJECT_NAME="ilp-check-$(openssl rand -hex 6)"' 'COMPOSE_PROJECT_NAME="${COMPOSE_PROJECT_NAME:-ilp-check}"'
breaks "a set that did not start passes" local-environment.sh "$tests/local-environment.bats" \
  'if ! set_of_services up --detach --pull never database server; then' 'if ! set_of_services up --detach --pull never database server && false; then'
breaks "the readiness is asked instead of the general health" local-environment.sh "$tests/local-environment.bats" \
  'body=$(ask /actuator/health $((' 'body=$(ask /actuator/health/readiness $(('
breaks "any status of the general health counts as UP" local-environment.sh "$tests/local-environment.bats" \
  ' and .status == "UP"' ''
breaks "an answer with an HTTP error counts" local-environment.sh "$tests/local-environment.bats" \
  'if [[ "$code" != 200 ]]; then' 'if false; then'
breaks "the wait for the server has no end in time" local-environment.sh "$tests/local-environment.bats" \
  'wait_seconds=180' 'wait_seconds=1800'
breaks "any list of languages is right" local-environment.sh "$tests/local-environment.bats" \
  'if ! jq -e -s --argjson expected' 'if false && ! jq -e -s --argjson expected'
breaks "a field that the description does not name is right in the list of languages" local-environment.sh "$tests/local-environment.bats" \
  '.[0] == $expected' '(.[0] | map({code, name})) == $expected'
breaks "a list of other languages is right" local-environment.sh "$tests/local-environment.bats" \
  '.[0] == $expected' '(.[0] | length) == 2'
breaks "any list with English in it is right" local-environment.sh "$tests/local-environment.bats" \
  '.[0] == $expected' '(.[0] | type == "array" and any(.[]; .code == "en"))'
breaks "the logs of the services are not shown after a failure" local-environment.sh "$tests/local-environment.bats" \
  'set_of_services logs --no-color' ':'
breaks "the data of the set stays after the check" local-environment.sh "$tests/local-environment.bats" \
  'down --volumes' 'down'
breaks "a set that was not removed passes" local-environment.sh "$tests/local-environment.bats" \
  '    status=1' '    :'
breaks "a failure is lost when the set is removed" local-environment.sh "$tests/local-environment.bats" \
  'exit "$status"' 'exit 0'
breaks "a password of the run is not hidden in the log" local-environment.sh "$tests/local-environment.bats" \
  'then echo "::add-mask::$password"; fi' 'then :; fi'
breaks "the passwords are the same in every run" local-environment.sh "$tests/local-environment.bats" \
  '$(openssl rand -hex 24)' '$(printf %048d 0)'
breaks "the server is open to the whole network" docker-compose.yml "$tests/compose-file.bats" \
  '"127.0.0.1:${ILP_SERVER_PORT:-8080}:8080"' '"${ILP_SERVER_PORT:-8080}:8080"'
breaks "the database is open outside the set" docker-compose.yml "$tests/compose-file.bats" \
  '    image: postgres:17.5' '    ports: ["5432:5432"]
    image: postgres:17.5'
breaks "a missing password of the administrator gets a value" docker-compose.yml "$tests/compose-file.bats" \
  '${ILP_DB_ADMIN_PASSWORD:?write it in the file .env, see .env.example}' '${ILP_DB_ADMIN_PASSWORD:-postgres}'
breaks "the database is called ready before its accounts are there" docker-compose.yml "$tests/compose-file.bats" \
  '"-h", "127.0.0.1", ' ''
breaks "the server does not wait for the database" docker-compose.yml "$tests/compose-file.bats" \
  $'database:\n        condition: service_healthy' $'database:\n        condition: service_started'
breaks "the examples are added without being asked for" docker-compose.yml "$tests/compose-file.bats" \
  '${ILP_LIQUIBASE_CONTEXTS:-!test}' '${ILP_LIQUIBASE_CONTEXTS:-test}'
breaks "the uploaded files are lost with the container" docker-compose.yml "$tests/compose-file.bats" \
  'files:/home/ilp/files' 'files:/tmp/files'
breaks "the refusal of the check of the local environment is hidden" checks.yml "$tests/workflow.bats" \
  'run: bash .github/scripts/local-environment.sh' 'run: bash .github/scripts/local-environment.sh || true'
breaks "All checks does not wait for the local environment" checks.yml "$tests/workflow.bats" \
  'image, local-environment, pipeline-steps]' 'image, pipeline-steps]'
breaks "the local environment is checked with the image of develop" checks.yml "$tests/workflow.bats" \
  '          ILP_SERVER_IMAGE: ilp-backend:local-check' '          ILP_SERVER_IMAGE: ghcr.io/samitova-ekaterina/ilp-backend:develop'
breaks "the summary guesses that an action without a result has failed" RunSummary.java "$tests/run-summary.bats" \
  '? "no result"' '? "failed"'
breaks "a server that never answers a question is waited for without a limit" local-environment.sh "$tests/local-environment.bats" \
  ' --max-time "$2"' ''
breaks "a missing program is taken for a server that is not healthy" local-environment.sh "$tests/local-environment.bats" \
  'if ! command -v "$tool" > /dev/null; then' 'if false; then'
breaks "the data of a developer moves to another name" docker-compose.yml "$tests/compose-file.bats" \
  'name: ilp' 'name: ilp-backend'
breaks "the port of the settings is not used" docker-compose.yml "$tests/compose-file.bats" \
  '${ILP_SERVER_PORT:-8080}' '8080'
breaks "the server asks for HTTPS on the computer of a developer" docker-compose.yml "$tests/compose-file.bats" \
  'SPRING_PROFILES_ACTIVE: local,json-logs' 'SPRING_PROFILES_ACTIVE: json-logs'
breaks "the summary does not say that the check was cancelled or not run" RunSummary.java "$tests/run-summary.bats" \
  'return "failure".equals(System.getenv("CHECK")) ? "no result"' 'return !SUCCESS.equals(System.getenv("CHECK")) ? "no result"'
breaks "two runs share one set" local-environment.sh "$tests/local-environment.bats" \
  'ilp-check-$(openssl rand -hex 6)' 'ilp-check'
breaks "the passwords of a run are printed in a terminal" local-environment.sh "$tests/local-environment.bats" \
  'if [[ "${GITHUB_ACTIONS:-}" = true ]]; then echo' 'if true; then echo'
breaks "an answer after the three minutes counts" local-environment.sh "$tests/local-environment.bats" \
  'if ((waited > wait_seconds)); then' 'if false; then'
breaks "the last pause goes over the three minutes" local-environment.sh "$tests/local-environment.bats" \
  'sleep $((left < pause ? left : pause))' 'sleep "$pause"'
breaks "the last question goes over the three minutes" local-environment.sh "$tests/local-environment.bats" \
  '$((left < ask_seconds ? left : ask_seconds))' '"$ask_seconds"'
breaks "a zero byte in an answer of the local server is dropped" local-environment.sh "$tests/local-environment.bats" \
  $' | tr \'\\000\' \'\\001\')' ')'
breaks "a zero byte in an answer of the deployed server is dropped" deploy.sh "$tests/deploy.bats" \
  $'"$SERVICE$1" | tr \'\\000\' \'\\001\')' '"$SERVICE$1")'
breaks "a zero byte in the answer of Render is dropped" deploy.sh "$tests/deploy.bats" \
  $'imgURL=$encoded" | tr \'\\000\' \'\\001\')' 'imgURL=$encoded")'
breaks "a zero byte in an answer of the analysis is dropped" new-issues.sh "$tests/new-issues.bats" \
  $' | tr \'\\000\' \'\\001\')' ')'
breaks "the summary calls a lost result passed" RunSummary.java "$tests/run-summary.bats" \
  'CHECK")) ? NO_RESULT : outcome("CHECK")' 'CHECK")) ? outcome("CHECK") : outcome("CHECK")'
breaks "a lost result does not fail the step" RunSummary.java "$tests/run-summary.bats" \
  'System.exit(1)' 'System.exit(0)'
breaks "the port of the computer changes the port of the server" docker-compose.yml "$tests/compose-file.bats" \
  '      SPRING_PROFILES_ACTIVE: local,json-logs' $'      SPRING_PROFILES_ACTIVE: local,json-logs\n      PORT: ${ILP_SERVER_PORT:-8080}'
# These two change both services at once, so the whole file is the text to replace.
breaks "the database and the server change their volumes" docker-compose.yml "$tests/compose-file.bats" \
  "$(cat "$compose")" "$(sed -e 's|- database:/var/lib/postgresql/data|- files:/home/ilp/files|' -e t -e 's|- files:/home/ilp/files|- database:/var/lib/postgresql/data|' "$compose")"
breaks "the owner and the application change their passwords in both services" docker-compose.yml "$tests/compose-file.bats" \
  "$(cat "$compose")" "$(sed -e 's/ILP_APP_PASSWORD: ${ILP_APP_PASSWORD:/ILP_APP_PASSWORD: ${LIQUIBASE_COMMAND_PASSWORD:/' -e t -e 's/LIQUIBASE_COMMAND_PASSWORD: ${LIQUIBASE_COMMAND_PASSWORD:/LIQUIBASE_COMMAND_PASSWORD: ${ILP_APP_PASSWORD:/' "$compose")"
breaks "the summary misses the lost answer whether only .md files changed" RunSummary.java "$tests/run-summary.bats" \
  'lost("READ", "MARKDOWN_ONLY")' 'false'
breaks "the summary misses the lost reason of the changed files" RunSummary.java "$tests/run-summary.bats" \
  'lost("READ", "REASON")' 'false'
breaks "the summary calls a lost number of the new issues none" RunSummary.java "$tests/run-summary.bats" \
  'lost("NEW_ISSUES", "ISSUES")' 'false'
breaks "the summary misses the lost time of the build" RunSummary.java "$tests/run-summary.bats" \
  'lost("BUILD", "BUILD_SECONDS")' 'false'
breaks "the summary misses the lost address of the published image" RunSummary.java "$tests/run-summary.bats" \
  'lost("PUBLISH", "ADDRESS")' 'false'
breaks "the summary misses the lost commit of the chosen image" RunSummary.java "$tests/run-summary.bats" \
  'lost("CHOOSE", "COMMIT")' 'false'
breaks "the summary misses the lost address of the chosen image" RunSummary.java "$tests/run-summary.bats" \
  'lost("CHOOSE", "ADDRESS")' 'false'
breaks "the summary calls a deployment with a lost request passed" RunSummary.java "$tests/run-summary.bats" \
  'lost("DEPLOY", "REQUEST")' 'false'
breaks "the summary misses the lost time of the new version" RunSummary.java "$tests/run-summary.bats" \
  'lost("DEPLOY", "WAITED")' 'false'
breaks "the summary misses the lost health of the server" RunSummary.java "$tests/run-summary.bats" \
  'lost("DEPLOY", "HEALTH")' 'false'
breaks "the summary calls a lost result of the tag develop kept" RunSummary.java "$tests/run-summary.bats" \
  'lost("TAG", "DEVELOP")' 'false'
breaks "Compose does not get the name of the set" local-environment.sh "$tests/local-environment.bats" \
  $'\nexport COMPOSE_PROJECT_NAME\n' $'\n'
breaks "the local check takes the Compose file that the computer names" local-environment.sh "$tests/local-environment.bats" \
  'docker compose --file docker-compose.yml "$@"' 'docker compose "$@"'
breaks "the local check takes the settings of a developer" local-environment.sh "$tests/local-environment.bats" \
  $'export COMPOSE_DISABLE_ENV_FILE=true\n' ''
breaks "the local check takes another file of settings" local-environment.sh "$tests/local-environment.bats" \
  'unset COMPOSE_ENV_FILES COMPOSE_PROFILES' 'unset COMPOSE_PROFILES'
breaks "the local check takes the profile of another project" local-environment.sh "$tests/local-environment.bats" \
  'unset COMPOSE_ENV_FILES COMPOSE_PROFILES' 'unset COMPOSE_ENV_FILES'
breaks "Bash judges the commit of the service" deploy.sh "$tests/deploy.bats" \
  $'jq -e --arg commit "$commit" \'.build | objects | .commit == $commit\' <<< "$body" > /dev/null' $'[[ "$(jq -r \'.build | objects | .commit | strings\' <<< "$body")" = "$commit" ]]'
breaks "Bash judges the readiness" deploy.sh "$tests/deploy.bats" \
  $'jq -e \'.status == "UP"\' <<< "$body" > /dev/null' $'[[ "$(jq -r \'.status | strings\' <<< "$body")" = UP ]]'
breaks "any text is a deployment number" deploy.sh "$tests/deploy.bats" \
  ' | select(test("\\Adep-[a-z0-9]+\\z"))' ''
breaks "any text is the overall health" deploy.sh "$tests/deploy.bats" \
  ' | select(test("\\A[A-Z_]+\\z"))' ''
breaks "the new issues of another project count" new-issues.sh "$tests/new-issues.bats" \
  ' and .key == $project' ''
breaks "All checks does not look at the local environment in a full run" all-checks.sh "$tests/all-checks.bats" \
  $'rule=\'all(.[]' $'rule=\'del(.["local-environment"]) | all(.[]'
breaks "All checks does not look at the local environment in a run of .md files" all-checks.sh "$tests/all-checks.bats" \
  '.changes.result == "success" and all(to_entries[] |' '.changes.result == "success" and all(del(.["local-environment"]) | to_entries[] |'
breaks "all sets share one volume of the database" docker-compose.yml "$tests/compose-file.bats" \
  $'\nvolumes:\n  database:' $'\nvolumes:\n  database:\n    name: ilp_database'
breaks "all sets share one volume of the files" docker-compose.yml "$tests/compose-file.bats" \
  $'\n  files:' $'\n  files:\n    name: ilp_files'
breaks "the server keeps the files outside its volume" docker-compose.yml "$tests/compose-file.bats" \
  '      SPRING_PROFILES_ACTIVE: local,json-logs' $'      SPRING_PROFILES_ACTIVE: local,json-logs\n      ILP_STORAGE_FOLDER: /tmp/ilp-files'
breaks "the database keeps the data outside its volume" docker-compose.yml "$tests/compose-file.bats" \
  '      POSTGRES_PASSWORD:' $'      PGDATA: /var/lib/postgresql/local-data\n      POSTGRES_PASSWORD:'
breaks "the server has another usual port" docker-compose.yml "$tests/compose-file.bats" \
  'ILP_SERVER_PORT:-8080' 'ILP_SERVER_PORT:-9080'
breaks "an empty port is not replaced by the usual one" docker-compose.yml "$tests/compose-file.bats" \
  '${ILP_SERVER_PORT:-' '${ILP_SERVER_PORT-'
breaks "an empty image is not replaced by the usual one" docker-compose.yml "$tests/compose-file.bats" \
  '${ILP_SERVER_IMAGE:-' '${ILP_SERVER_IMAGE-'
breaks "an empty choice of the examples is not replaced by the usual one" docker-compose.yml "$tests/compose-file.bats" \
  '${ILP_LIQUIBASE_CONTEXTS:-' '${ILP_LIQUIBASE_CONTEXTS-'
breaks "the image of the database is read as text" checks.yml "$tests/workflow.bats" \
  $'docker compose --file docker-compose.yml --env-file .env.example config --format json | jq -r \'.services.database.image // empty\'' $'sed -n \'s/^ *image: \\(postgres[^ ]*\\)$/\\1/p\' docker-compose.yml'
breaks "a passed step without its report counts" RunSummary.java "$tests/run-summary.bats" \
  '!NO_REPORT.equals(result) && ' ''
breaks "a report without mutants counts" RunSummary.java "$tests/run-summary.bats" \
  'numbers[0] == 0 ? NO_REPORT' 'false ? NO_REPORT'
breaks "the summary does not ask how the step of the tests ended" RunSummary.java "$tests/run-summary.bats" \
  'required("TESTS",' 'required("NOBODY",'
breaks "the summary does not ask how the step of the tests with a real database ended" RunSummary.java "$tests/run-summary.bats" \
  'required("INTEGRATION_TESTS",' 'required("NOBODY",'
breaks "the summary does not ask how the step of the coverage ended" RunSummary.java "$tests/run-summary.bats" \
  'required("COVERAGE",' 'required("NOBODY",'
breaks "the summary does not ask how the step of the mutants ended" RunSummary.java "$tests/run-summary.bats" \
  'required("MUTATION",' 'required("NOBODY",'
breaks "the summary does not ask how the step of the tests with fake commands ended" RunSummary.java "$tests/run-summary.bats" \
  'required("FAKE_COMMANDS",' 'required("NOBODY",'
breaks "the summary does not ask how the step of the tests with a fake registry ended" RunSummary.java "$tests/run-summary.bats" \
  'required("FAKE_REGISTRY",' 'required("NOBODY",'
breaks "the summary does not ask how the step of the tests of the rules ended" RunSummary.java "$tests/run-summary.bats" \
  'required("RUN_RULES",' 'required("NOBODY",'
breaks "the summary misses the lost number of the libraries" RunSummary.java "$tests/run-summary.bats" \
  'required("TRIVY", number(' 'required("NOBODY", number('
breaks "the summary misses the lost number of the vulnerabilities" RunSummary.java "$tests/run-summary.bats" \
  'required("TRIVY", vulnerabilities(' 'required("NOBODY", vulnerabilities('
breaks "the summary misses the lost number of the broken copies" RunSummary.java "$tests/run-summary.bats" \
  'lost("BROKEN_COPIES", "COPIES")' 'false'
breaks "the summary misses the lost number of the caught copies" RunSummary.java "$tests/run-summary.bats" \
  'lost("BROKEN_COPIES", "CAUGHT")' 'false'
breaks "the summary misses the lost number of the unchecked copies" RunSummary.java "$tests/run-summary.bats" \
  'lost("BROKEN_COPIES", "UNCHECKED")' 'false'
breaks "the summary misses the lost part of the copies" RunSummary.java "$tests/run-summary.bats" \
  'lost("BROKEN_COPIES", "PART")' 'false'
breaks "the summary misses the lost answer whether the image was there" RunSummary.java "$tests/run-summary.bats" \
  'lost("PUBLISH", "FOUND")' 'false'
breaks "the summary calls an image that was there already a new one" RunSummary.java "$tests/run-summary.bats" \
  '&& lost("PUBLISH", "AGAIN")' '&& false'
breaks "a volume lies in the memory of the computer" docker-compose.yml "$tests/compose-file.bats" \
  $'\nvolumes:\n  database:' $'\nvolumes:\n  database:\n    driver_opts: {type: tmpfs, device: tmpfs}'
breaks "a sign before the deployment number is passed over" deploy.sh "$tests/deploy.bats" \
  '\\Adep-' 'dep-'
breaks "a sign before the overall health is passed over" deploy.sh "$tests/deploy.bats" \
  '\\A[A-Z_]' '[A-Z_]'
breaks "the names stand without the lost number of the vulnerabilities" RunSummary.java "$tests/run-summary.bats" \
  'NO_REPORT.equals(critical) || names' 'names'
breaks "the log does not say which image is tried" local-environment.sh "$tests/local-environment.bats" \
  'echo "The image of the server: ' ': "The image of the server: '
breaks "a redirect of Render counts as a confirmation" deploy.sh "$tests/deploy.bats" \
  ' || ! "$code" =~ ^2[0-9][0-9]$ ]]' ' ]]'
breaks "a redirect counts as an answer of the analysis" new-issues.sh "$tests/new-issues.bats" \
  $'&& [[ "${out##*$\'\\n\'}" = 200 ]] ' ''
breaks "the measures are read in any form" new-issues.sh "$tests/new-issues.bats" \
  $'if ! has_form \'.component.measures' $'if false && ! has_form \'.component.measures'
breaks "the pages of the list are read in any form" new-issues.sh "$tests/new-issues.bats" \
  $'if ! has_form \'(.paging' $'if false && ! has_form \'(.paging'
breaks "a folder in memory lies inside the volume of the files" docker-compose.yml "$tests/compose-file.bats" \
  $'      - files:/home/ilp/files\n' $'      - files:/home/ilp/files\n      - type: tmpfs\n        target: /home/ilp/files/materials\n'
breaks "a folder of the computer lies inside the volume of the files" docker-compose.yml "$tests/compose-file.bats" \
  $'      - files:/home/ilp/files\n' $'      - files:/home/ilp/files\n      - ./local:/home/ilp/files/materials\n'
breaks "a damaged report of a passed step counts" RunSummary.java "$tests/run-summary.bats" \
  ' && !DAMAGED.equals(result)' ''
breaks "one report without tests hides behind the others" RunSummary.java "$tests/run-summary.bats" \
  'if (numbers[0] == 0) {' 'if (false) {'
breaks "more failed tests than tests count" RunSummary.java "$tests/run-summary.bats" \
  ' || bad + left > number(xml, "tests")' ''
breaks "a number below zero counts" RunSummary.java "$tests/run-summary.bats" \
  'if (value < 0) {' 'if (false) {'
breaks "a missing number counts as zero" RunSummary.java "$tests/run-summary.bats" \
  'String.valueOf(xml.getAttributeValue(null, name))' 'xml.getAttributeValue(null, name) == null ? "0" : xml.getAttributeValue(null, name)'
breaks "a mutant without a result counts as one that was not noticed" RunSummary.java "$tests/run-summary.bats" \
  'if (!detected.equals("true") && !detected.equals("false")) {' 'if (false) {'
breaks "a report is not read to its end" RunSummary.java "$tests/run-summary.bats" \
  $'while (xml.hasNext()) {\n                int event' $'for (int step = 0; step < 3 && xml.hasNext(); step++) {\n                int event'
breaks "the summary does not name the lost answer of the lookup when nothing was published" RunSummary.java "$tests/run-summary.bats" \
  '!lost("LOOKUP", "FOUND")' 'true'
breaks "tests with a fake registry that have passed count as not run" RunSummary.java "$tests/run-summary.bats" \
  ' && !SUCCESS.equals(System.getenv("FAKE_REGISTRY"))' ''
breaks "a coverage without lines counts" RunSummary.java "$tests/run-summary.bats" \
  'lines[1] == 0 ? NO_REPORT' 'false ? NO_REPORT'
breaks "a cut answer of Render counts as a confirmation" deploy.sh "$tests/deploy.bats" \
  'if [[ "$status" -ne 0 || ' 'if [[ '
breaks "a measure without a name is passed over" new-issues.sh "$tests/new-issues.bats" \
  '(.metric | type == "string" and test("\\A[a-z][a-z0-9_]*\\z"))' 'true'
breaks "a passed step with failed tests counts" RunSummary.java "$tests/run-summary.bats" \
  ' && !contradicts;' ';'
breaks "a group without tests hides behind the others" RunSummary.java "$tests/run-summary.bats" \
  'number(xml, "tests") == 0 || ' ''
breaks "a deployment stopped while it waited is called not checked" RunSummary.java "$tests/run-summary.bats" \
  'case "cancelled" -> "cancelled: the step was stopped while it waited";' 'case "cancelled" -> "not checked";'
breaks "a version that has answered is said not to have answered when the step ends badly" RunSummary.java "$tests/run-summary.bats" \
  'if (waited != null && !waited.isBlank()) {' 'if (SUCCESS.equals(System.getenv("DEPLOY"))) {'
breaks "the row of the tag says that no version answered when one did" RunSummary.java "$tests/run-summary.bats" \
  ': "not moved: the step of the deployment ended badly after the new version had answered"' ': "not moved: the deployment did not succeed"'
breaks "the health that was read is not told when the step ends badly" RunSummary.java "$tests/run-summary.bats" \
  'if (health == null || health.isBlank()) {' 'if (!SUCCESS.equals(System.getenv("DEPLOY"))) {'
breaks "an empty number of the list is passed over" new-issues.sh "$tests/new-issues.bats" \
  ' and ((has("total") | not) or .total != null)' ''
breaks "another word of README about Docker passes" check-readme.sh "$tests/compose-file.bats" \
  $'by hand: the lines with + are those of README."\n  exit 1' $'by hand: the lines with + are those of README."\n  exit 0'
breaks "README passes without the section about the set" check-readme.sh "$tests/compose-file.bats" \
  '"/dev/stderr"; exit 1 }' '"/dev/stderr" }'
breaks "in the section about the set only the lines that name Docker are compared" check-readme.sh "$tests/compose-file.bats" \
  'section || tolower' 'tolower'
breaks "a line of README about Compose or a volume is not compared" check-readme.sh "$tests/compose-file.bats" \
  '|compose|volume' ''
breaks "a hidden part of README is not compared" check-readme.sh "$tests/compose-file.bats" \
  '|<!--|<details' ''
breaks "Docker with a capital letter is not noticed" check-readme.sh "$tests/compose-file.bats" \
  'tolower($0)' '$0'
breaks "the volume of the files cannot be written to" docker-compose.yml "$tests/compose-file.bats" \
  $'      - files:/home/ilp/files\n' $'      - files:/home/ilp/files:ro\n'
breaks "the server starts also without the database" docker-compose.yml "$tests/compose-file.bats" \
  $'database:\n        condition: service_healthy' $'database:\n        condition: service_healthy\n        required: false'
breaks "the check of the database is turned off" docker-compose.yml "$tests/compose-file.bats" \
  '      interval: 2s' $'      disable: true\n      interval: 2s'
breaks "a measure with an empty name is passed over" new-issues.sh "$tests/new-issues.bats" \
  ' and test("\\A[a-z][a-z0-9_]*\\z")' ''
breaks "a count without a value hides behind another one" new-issues.sh "$tests/new-issues.bats" \
  '(.metric != "new_violations" or .value != null or .period != null or (.periods | . != null and . != []))' 'true'
breaks "a copy of the reports in a folder inside is counted" RunSummary.java "$tests/run-summary.bats" \
  'Files.list(folder)' 'Files.walk(folder)'
breaks "a report of the tests that cannot be opened stops the summary" RunSummary.java "$tests/run-summary.bats" \
  $'} catch (IOException | XMLStreamException | NumberFormatException e) {\n                return damaged(report, e);' $'} catch (IOException e) {\n                throw new UncheckedIOException(e);\n            } catch (XMLStreamException | NumberFormatException e) {\n                return damaged(report, e);'
breaks "a folder of reports that cannot be read stops the summary" RunSummary.java "$tests/run-summary.bats" \
  'return damaged(folder, e);' 'throw new UncheckedIOException(e);'
breaks "a coverage that cannot be opened stops the summary" RunSummary.java "$tests/run-summary.bats" \
  $'} catch (IOException | XMLStreamException | NumberFormatException e) {\n            return damaged(report, e);' $'} catch (IOException e) {\n            throw new UncheckedIOException(e);\n        } catch (XMLStreamException | NumberFormatException e) {\n            return damaged(report, e);'
breaks "a report of the mutants that cannot be opened stops the summary" RunSummary.java "$tests/run-summary.bats" \
  $'} catch (IOException | XMLStreamException e) {\n            return damaged(report, e);' $'} catch (IOException e) {\n            throw new UncheckedIOException(e);\n        } catch (XMLStreamException e) {\n            return damaged(report, e);'
breaks "a report that is a broken link counts as no report" RunSummary.java "$tests/run-summary.bats" \
  'Files.notExists(path, LinkOption.NOFOLLOW_LINKS)' 'Files.notExists(path)'
breaks "the last of two totals of the coverage counts" RunSummary.java "$tests/run-summary.bats" \
  'if (++lines[2] > 1) {' 'if (false) {'
breaks "the sum of the tests runs over" RunSummary.java "$tests/run-summary.bats" \
  $'        long all = 0;' $'        int all = 0;'
breaks "the sum of the failed tests runs over" RunSummary.java "$tests/run-summary.bats" \
  '(long) number(xml, "failures")' 'number(xml, "failures")'
breaks "the sum of the lines runs over" RunSummary.java "$tests/run-summary.bats" \
  'long[] lines = new long[3];' 'int[] lines = new int[3];'
breaks "a strange file among the reports of Gradle is counted" RunSummary.java "$tests/run-summary.bats" \
  'files.filter(file -> file.getFileName().toString().startsWith(GRADLE_REPORT))' 'files.filter(file -> true)'
breaks "a file of Gradle that is not a report is read" RunSummary.java "$tests/run-summary.bats" \
  '.filter(file -> file.getFileName().toString().endsWith(".xml"))' ''
breaks "a report under the name of another class is counted" RunSummary.java "$tests/run-summary.bats" \
  'if (file.startsWith(GRADLE_REPORT)' 'if (false'
breaks "a folder of bats that cannot be opened counts as no report" RunSummary.java "$tests/run-summary.bats" \
  'Files.isDirectory(folder) && absent(report)' 'absent(report)'
breaks "a group of bats that did not run has a damaged report" RunSummary.java "$tests/run-summary.bats" \
  'absent(folder) || Files.isDirectory(folder)' 'Files.isDirectory(folder)'
breaks "a report whose name only begins with the class is counted" RunSummary.java "$tests/run-summary.bats" \
  '!file.equals(GRADLE_REPORT + xml.getAttributeValue(null, "name") + ".xml")' '!file.startsWith(GRADLE_REPORT + xml.getAttributeValue(null, "name"))'
# The messages in Teams.
breaks "the job that writes to Teams may change the repository" send-logs.yml "$tests/pipeline-logs.bats" \
  $'contents: read\n    # A minute and a half' $'contents: write\n    # A minute and a half'
breaks "a job without rights of its own may read" send-logs.yml "$tests/pipeline-logs.bats" \
  'permissions: {}' 'permissions: read-all'
breaks "a red run of a task branch gives no message" write-to-teams.sh "$tests/teams-message.bats" \
  '"$main_branch" = false && "$red" = false' '"$main_branch" = false'
breaks "every green run gives a message" write-to-teams.sh "$tests/teams-message.bats" \
  '"$main_branch" = false && "$red" = false' 'false = true'
breaks "a run that is out of time is not red" write-to-teams.sh "$tests/teams-message.bats" \
  'failure | timed_out |' 'failure |'
breaks "a run that could not start is not red" write-to-teams.sh "$tests/teams-message.bats" \
  'timed_out | startup_failure' 'timed_out'
breaks "a pull request from develop counts as a run of develop" write-to-teams.sh "$tests/teams-message.bats" \
  '&& [[ "$EVENT" = push || "$EVENT" = workflow_dispatch ]]' ''
breaks "a start by hand gives no message" write-to-teams.sh "$tests/teams-message.bats" \
  '"$EVENT" = push || "$EVENT" = workflow_dispatch' '"$EVENT" = push'
breaks "the runs of main give no message" write-to-teams.sh "$tests/teams-message.bats" \
  '"$BRANCH" = develop || "$BRANCH" = main' '"$BRANCH" = develop'
breaks "a missing address of Teams makes the step red" write-to-teams.sh "$tests/teams-message.bats" \
  $'No message is sent."\n  exit 0' $'No message is sent."\n  exit 1'
breaks "the messages go without HTTPS" write-to-teams.sh "$tests/teams-message.bats" \
  '^https://[^[:space:]]+$' '^http'
breaks "an unknown outcome of the deployment is called none" write-to-teams.sh "$tests/teams-message.bats" \
  '  deployment=unknown' '  deployment=skipped'
breaks "a list of the jobs that cannot be read holds back the message" write-to-teams.sh "$tests/teams-message.bats" \
  '    if is_list_of_the_run "$work/jobs.json"; then' '    is_list_of_the_run "$work/jobs.json" || exit 1; if true; then'
breaks "a list of the jobs that was not given holds back the message" write-to-teams.sh "$tests/teams-message.bats" \
  $'|| deployment=unknown\n    fi\n  fi' $'|| deployment=unknown\n    fi\n  else exit 0\n  fi'
breaks "the list of the jobs is not checked before the message" write-to-teams.sh "$tests/teams-message.bats" \
  'if is_list_of_the_run "$work/jobs.json"; then' 'if true; then'
breaks "a list whose transfer broke off is believed" write-to-teams.sh "$tests/teams-message.bats" \
  'jobs?per_page=100") && [[' 'jobs?per_page=100" || true) && [['
breaks "only ten jobs are asked for the message" write-to-teams.sh "$tests/teams-message.bats" \
  'per_page=100' 'per_page=10'
breaks "the second page of the jobs is asked for the message" write-to-teams.sh "$tests/teams-message.bats" \
  '--output "$work/jobs.json" ' '--output "$work/jobs.json" --url-query page=2 '
breaks "a list that fails to be read again holds back the message" write-to-teams.sh "$tests/teams-message.bats" \
  '"$work/jobs.json") || deployment=unknown' '"$work/jobs.json")'
breaks "a red run without a deployment looks like a green one" write-to-teams.sh "$tests/teams-message.bats" \
  $'then deployment="no deployment"; fi\nfi\n' $'then deployment="no deployment"; fi\nfi\nif [[ -z "$deployment" ]]; then CONCLUSION=success; fi\n'
breaks "the card about main names develop" write-to-teams.sh "$tests/teams-message.bats" \
  $'then deployment="no deployment"; fi\nfi\n' $'then deployment="no deployment"; fi\nBRANCH=develop\nfi\n'
breaks "the button of a red pull request opens another page" write-to-teams.sh "$tests/teams-message.bats" \
  $'then deployment="no deployment"; fi\nfi\n' $'then deployment="no deployment"; fi\nelse RUN_URL=https://github.com\nfi\n'
breaks "the reason of a refused list is not shown" write-to-teams.sh "$tests/teams-message.bats" \
  'if is_list_of_the_run "$work/jobs.json"; then' 'if is_list_of_the_run "$work/jobs.json" > /dev/null; then'
breaks "a list that cannot be read counts as right for the message" job-list.sh "$tests/teams-message.bats" \
  '|| wrong="it cannot be read"' '|| wrong=""'
breaks "a list that cannot be read counts as right for the logs" job-list.sh "$tests/pipeline-logs.bats" \
  '|| wrong="it cannot be read"' '|| wrong=""'
breaks "a try without a code is taken for an answer" write-to-teams.sh "$tests/teams-message.bats" \
  '-z "$code" || "$code" = 000' '"$code" = 000'
breaks "the card names the commit of develop and not that of the run" write-to-teams.sh "$tests/teams-message.bats" \
  '${COMMIT:0:7}' '${GITHUB_SHA:0:7}'
breaks "the second try sends an empty message" write-to-teams.sh "$tests/teams-message.bats" \
  '  sleep "$pause"' '  : > "$work/message"; sleep "$pause"'
breaks "the time of the pause before a try is not counted" write-to-teams.sh "$tests/teams-message.bats" \
  '! time_for "$pause"' '! time_for 0'
breaks "the sending to Teams ends some seconds too late" write-to-teams.sh "$tests/teams-message.bats" \
  '+ send_seconds))' '+ send_seconds + 14))'
breaks "an address that curl does not take is said to have been reached perhaps" write-to-teams.sh "$tests/teams-message.bats" \
  '1 | 2 | 3 | 4 | 60 | 77 | 126 | 127) break ;;' ''
breaks "a curl that does not start is said to have reached Teams perhaps" write-to-teams.sh "$tests/teams-message.bats" \
  '1 | 2 | 3 | 4 | 60' '1 | 3 | 60'
breaks "a missing curl is said to have reached Teams perhaps" write-to-teams.sh "$tests/teams-message.bats" \
  ' | 126 | 127)' ')'
breaks "a pause that ends late moves the last try beyond its time" write-to-teams.sh "$tests/teams-message.bats" \
  'if ! time_for 0; then break; fi' ''
breaks "a try right at the end of its time is given up" write-to-teams.sh "$tests/teams-message.bats" \
  'if ! time_for 0; then break; fi' 'if ! time_for 1; then break; fi'
breaks "the card of a red run has no version" write-to-teams.sh "$tests/teams-message.bats" \
  'title: "Open the run", url: $url}]}}]}' 'title: "Open the run", url: $url}]}}]} | if $red == "true" then del(.attachments[0].content.version) else . end'
breaks "a deployment that is not known makes a red run green" write-to-teams.sh "$tests/teams-message.bats" \
  '# The name of the branch is a text' $'if [[ "$deployment" = unknown ]]; then CONCLUSION=success; fi\n# The name of the branch is a text'
breaks "the pause between the questions to GitHub has a unit that curl does not take" write-to-teams.sh "$tests/teams-message.bats" \
  '--retry-delay 5 ' '--retry-delay 5s '
breaks "the pause between the questions to GitHub has no length" write-to-teams.sh "$tests/teams-message.bats" \
  '--retry-delay 5 ' '--retry-delay '
breaks "a header of the message is cut in two" write-to-teams.sh "$tests/teams-message.bats" \
  "--header 'Content-Type: application/json'" '--header Content-Type: application/json'
breaks "a failed agreement on HTTPS is not tried again" write-to-teams.sh "$tests/teams-message.bats" \
  '5 | 6 | 7 | 35) ;;' '5 | 6 | 7) ;;'
breaks "a red pull request from develop names a deployment" write-to-teams.sh "$tests/teams-message.bats" \
  'if [[ "$main_branch" = true && ' 'if [[ ( "$BRANCH" = develop || "$BRANCH" = main ) && '
breaks "the card has no version" write-to-teams.sh "$tests/teams-message.bats" \
  'version: "1.4",' ''
breaks "the heading of the card has no kind" write-to-teams.sh "$tests/teams-message.bats" \
  'type: "TextBlock", ' ''
breaks "the facts of the card have no kind" write-to-teams.sh "$tests/teams-message.bats" \
  'type: "FactSet", ' ''
breaks "the text of the answer of Teams mixes with its code" write-to-teams.sh "$tests/teams-message.bats" \
  '--output "$work/answer" ' ''
breaks "Teams gets the name of a file and not the card" write-to-teams.sh "$tests/teams-message.bats" \
  '--data-binary "@$work/message"' '--data-binary "$work/message"'
breaks "a message that was taken is sent again when its answer breaks off" write-to-teams.sh "$tests/teams-message.bats" \
  '|| failure=$?' '|| { failure=$?; code=000; }'
breaks "only the last answer of Teams is told" write-to-teams.sh "$tests/teams-message.bats" \
  'answers="$answers${answers:+, }$answer"' 'answers="$answer"'
breaks "a refused connection is not tried again" write-to-teams.sh "$tests/teams-message.bats" \
  '5 | 6 | 7 | 35) ;;' '5 | 6 | 35) ;;'
breaks "a connection that was closed without an answer is tried again" write-to-teams.sh "$tests/teams-message.bats" \
  $'        *) reached=true; break ;;' $'        *) reached=true ;;'
breaks "a refusal of Teams is sent again" write-to-teams.sh "$tests/teams-message.bats" \
  $'esac\n      ;;\n    *) reached=true; break ;;' $'esac\n      ;;\n    *) reached=true ;;'
breaks "a busy Teams is not asked again" write-to-teams.sh "$tests/teams-message.bats" \
  '408 | 429 | 500' '408 | 500'
breaks "the sending to Teams has no end" write-to-teams.sh "$tests/teams-message.bats" \
  '((try >= 5)) || ! time_for "$pause"' '((try >= 50))'
breaks "the outcome of another job is taken for the deployment" write-to-teams.sh "$tests/teams-message.bats" \
  '.name == "Deploy to Render"' '.name != ""'
breaks "the card holds the whole number of the commit" write-to-teams.sh "$tests/teams-message.bats" \
  '${COMMIT:0:7}' '$COMMIT'
breaks "the message is a simple text and not a card" write-to-teams.sh "$tests/teams-message.bats" \
  'application/vnd.microsoft.card.adaptive' 'text/plain'
breaks "a refusal of Teams counts as taken" write-to-teams.sh "$tests/teams-message.bats" \
  '200 | 202)' '200 | 202 | 4??)'
breaks "the answer 202 of Teams counts as a refusal" write-to-teams.sh "$tests/teams-message.bats" \
  '200 | 202)' '200)'
breaks "the address of Teams gets into the log" write-to-teams.sh "$tests/teams-message.bats" \
  '--globoff --silent --max-time' '--globoff --silent --show-error --max-time'
breaks "a question to Teams has no limit" write-to-teams.sh "$tests/teams-message.bats" \
  ' --max-time "$try_seconds"' ''
breaks "Teams gets the key of GitHub" write-to-teams.sh "$tests/teams-message.bats" \
  $'--header \'Content-Type: application/json\' --data-binary' '--header "X: $GITHUB_KEY" --data-binary'
breaks "the message waits longer than its job" send-logs.yml "$tests/teams-message.bats" \
  '    timeout-minutes: 10' '    timeout-minutes: 5'
breaks "a refusal of Teams is said to be a message that has not come" write-to-teams.sh "$tests/teams-message.bats" \
  $'esac\n      ;;\n    *) reached=true; break ;;' $'esac\n      ;;\n    *) break ;;'
breaks "a timeout is said to be a message that has not come" write-to-teams.sh "$tests/teams-message.bats" \
  '28) reached=true ;;' '28) ;;'
breaks "a message that cannot have come is said to have come perhaps" write-to-teams.sh "$tests/teams-message.bats" \
  'reached=false' 'reached=true'
breaks "a skipped run counts as red" write-to-teams.sh "$tests/teams-message.bats" \
  'timed_out | startup_failure' 'timed_out | skipped | startup_failure'
breaks "a red start by hand of a task branch gives no message" write-to-teams.sh "$tests/teams-message.bats" \
  '"$main_branch" = false && "$red" = false' '"$main_branch" = false && ( "$red" = false || "$EVENT" != pull_request )'
breaks "a red run looks like a green one" write-to-teams.sh "$tests/teams-message.bats" \
  'then "Attention"' 'then "Good"'
breaks "a redirect of GitHub counts as the list of the jobs" write-to-teams.sh "$tests/teams-message.bats" \
  ' && [[ "$code" = 200 ]]' ''
breaks "a list without the deployment is told as no deployment" write-to-teams.sh "$tests/teams-message.bats" \
  '| .conclusion] end)' '| .conclusion] | if . == [] then ["skipped"] else . end end)'
breaks "an empty list of the jobs is told as no deployment in every run" write-to-teams.sh "$tests/teams-message.bats" \
  '.jobs == [] and $conclusion == "startup_failure"' '.jobs == []'
breaks "the job of the deployment gets another name than in the message" checks.yml "$tests/teams-message.bats" \
  'name: Deploy to Render' 'name: Deploy the server'
breaks "a deployment that waits for an action is told as unknown" write-to-teams.sh "$tests/teams-message.bats" \
  '.[0] // "unknown"' '(.[0] | select(. != "action_required")) // "unknown"'
breaks "the message is sent as plain text" write-to-teams.sh "$tests/teams-message.bats" \
  'Content-Type: application/json' 'Content-Type: text/plain'
breaks "the first of two deployments is told" write-to-teams.sh "$tests/teams-message.bats" \
  '| if length == 1 then' '| if length > 0 then'
breaks "a deployment without an outcome is told as null" write-to-teams.sh "$tests/teams-message.bats" \
  '.[0] // "unknown"' '.[0]'
breaks "the message carries a second text" write-to-teams.sh "$tests/teams-message.bats" \
  '--data-binary "@$work/message"' '--data-binary junk --data-binary "@$work/message"'
breaks "the logs carry a second text" send-logs.sh "$tests/pipeline-logs.bats" \
  '--data-binary "@$work/body"' '--data-binary junk --data-binary "@$work/body"'
breaks "the site is open to the whole network" docker-compose.yml "$tests/compose-file.bats" \
  '"127.0.0.1:${ILP_SITE_PORT:-8081}:80"' '"${ILP_SITE_PORT:-8081}:80"'
breaks "the port of the site in the settings is not used" docker-compose.yml "$tests/compose-file.bats" \
  '${ILP_SITE_PORT:-8081}' '8081'
breaks "an empty port of the site is not replaced by the usual one" docker-compose.yml "$tests/compose-file.bats" \
  '${ILP_SITE_PORT:-8081}' '${ILP_SITE_PORT-8081}'
breaks "the folder of the front end in the settings is not used" docker-compose.yml "$tests/compose-file.bats" \
  '${ILP_FRONTEND_FOLDER:-../ilp-frontend}' '../ilp-frontend'
breaks "an empty folder of the front end is not replaced by the usual one" docker-compose.yml "$tests/compose-file.bats" \
  '${ILP_FRONTEND_FOLDER:-../ilp-frontend}' '${ILP_FRONTEND_FOLDER-../ilp-frontend}'
breaks "the site sends the requests to another place" docker-compose.yml "$tests/compose-file.bats" \
  'http://server:8080' 'http://localhost:8080'
breaks "the image of the site is looked for in a registry" docker-compose.yml "$tests/compose-file.bats" \
  '    build: ${ILP_FRONTEND_FOLDER' '    image: ilp-frontend:local
    build: ${ILP_FRONTEND_FOLDER'
breaks "the site starts without the server" docker-compose.yml "$tests/compose-file.bats" \
  '    depends_on:
      # Not until the server is healthy: the site opens also without it.
      - server
' ''
breaks "the check of the local environment starts the site too" local-environment.sh "$tests/local-environment.bats" \
  '--pull never database server; then' '--pull never; then'
breaks "a server that writes no log for the search is not noticed" local-environment.sh "$tests/local-environment.bats" \
  'if [[ "$log" = missing ]]; then' 'if [[ "$log" = nothing ]]; then'
breaks "an empty log is taken for a written one" local-environment.sh "$tests/local-environment.bats" \
  ' && test -s logs/server.log; then' '; then'
breaks "a folder in the place of the log is taken for a written one" local-environment.sh "$tests/local-environment.bats" \
  'if test -f logs/server.log && ' 'if '
breaks "a question about the log that failed is called a missing log" local-environment.sh "$tests/local-environment.bats" \
  '|| log=""' '|| log=missing'
breaks "Git Bash rewrites the path to the log" local-environment.sh "$tests/local-environment.bats" \
  "sh -c 'if test -f logs/server.log && test -s logs/server.log; then echo written; else echo missing; fi'" "test -s /home/ilp/logs/server.log && echo written"
breaks "the reason of a failure does not reach the summary" local-environment.sh "$tests/local-environment.bats" \
  '  because "$1"
' ''
breaks "a failure of the check names no reason" local-environment.sh "$tests/local-environment.bats" \
  '|| stop "The server gave no right answer to /api/v1/languages."' '|| exit 1'
breaks "a removal that failed is not told to the summary" local-environment.sh "$tests/local-environment.bats" \
  '    echo "removed=false" >> "$GITHUB_OUTPUT"
' ''
breaks "a check that has passed without the removal of its set is called passed" RunSummary.java "$tests/run-summary.bats" \
  'SUCCESS.equals(System.getenv("CHECK")) ? NO_RESULT : "not confirmed' 'false ? NO_RESULT : "not confirmed'
breaks "a set that is not removed hides the reason of the failure before it" local-environment.sh "$tests/local-environment.bats" \
  'if [[ "$status" -eq 0 ]]; then because' 'if true; then because'
breaks "the summary does not get the reason of the failure of the local environment" checks.yml "$tests/workflow.bats" \
  '          WHY: ${{ steps.check.outputs.why }}
' ''
breaks "the summary gets the reason of the local environment from the step that builds the image" checks.yml "$tests/workflow.bats" \
  'steps.check.outputs.why' 'steps.build.outputs.why'
breaks "the script writes the reason under a name that the summary does not get" local-environment.sh "$tests/workflow.bats" \
  'echo "why=$1"' 'echo "reason=$1"'
breaks "the summary does not get the result of the mutation tests" checks.yml "$tests/workflow.bats" \
  '          MUTATION: ${{ steps.mutation.outcome }}
' ''
breaks "the summary leaves out why the local environment failed" RunSummary.java "$tests/run-summary.bats" \
  'if (!"failure".equals(System.getenv("CHECK"))) {
            return rows;' 'if (true) {
            return rows;'
breaks "a reason that is not named is passed over" RunSummary.java "$tests/run-summary.bats" \
  '"not named: the log says what happened"' '"none"'
breaks "the search in the log starts without being asked for" docker-compose.yml "$tests/compose-file.bats" \
  $'elasticsearch:9.6.0\n    profiles: [log-search]\n' $'elasticsearch:9.6.0\n'
breaks "the site speaks another protocol than the browser" docker-compose.yml "$tests/compose-file.bats" \
  '"127.0.0.1:${ILP_SITE_PORT:-8081}:80"' '"127.0.0.1:${ILP_SITE_PORT:-8081}:80/udp"'
breaks "the site takes the name of the server in the network of the set" docker-compose.yml "$tests/compose-file.bats" \
  '    environment:
      ILP_SERVER_ADDRESS:' '    networks: {default: {aliases: [server]}}
    environment:
      ILP_SERVER_ADDRESS:'
breaks "Kibana gets any port when its setting is empty" docker-compose.yml "$tests/compose-file.bats" \
  '${ILP_KIBANA_PORT:-5601}' '${ILP_KIBANA_PORT-5601}'
breaks "Kibana is open to the whole network" docker-compose.yml "$tests/compose-file.bats" \
  '"127.0.0.1:${ILP_KIBANA_PORT:-5601}:5601"' '"${ILP_KIBANA_PORT:-5601}:5601"'
breaks "Elasticsearch is open outside the set" docker-compose.yml "$tests/compose-file.bats" \
  '    environment:
      discovery.type: single-node' '    ports: ["127.0.0.1:9200:9200"]
    environment:
      discovery.type: single-node'
breaks "Filebeat has no limit of memory" docker-compose.yml "$tests/compose-file.bats" \
  '    mem_limit: 256m
' ''
breaks "Kibana is of another version" docker-compose.yml "$tests/compose-file.bats" \
  $'kibana/kibana:9.6.0\n    profiles: [log-search]\n    depends_on:\n      elasticsearch:' $'kibana/kibana:9.5.9\n    profiles: [log-search]\n    depends_on:\n      elasticsearch:'
breaks "the saved search is sent before Kibana answers" docker-compose.yml "$tests/compose-file.bats" \
  $'      kibana:\n        condition: service_healthy' $'      kibana:\n        condition: service_started'
breaks "a refusal of Kibana to take the saved search is not said" docker-compose.yml "$tests/compose-file.bats" \
  '"--show-error", "--fail-with-body"]' '"--show-error"]'
breaks "a start whose saved search was refused looks like a good one" docker-compose.yml "$tests/compose-file.bats" \
  'condition: service_completed_successfully' 'condition: service_started'
breaks "the saved search is put at another address than README names" docker-compose.yml "$tests/compose-file.bats" \
  'discover_sessions/request-by-number' 'discover_sessions/request'
breaks "Filebeat reads the logs of all containers" docker-compose.yml "$tests/compose-file.bats" \
  '- logs:/logs:ro' '- /var/lib/docker/containers:/logs:ro'
breaks "the server writes its log where Filebeat does not look" docker-compose.yml "$tests/compose-file.bats" \
  '/home/ilp/logs/server.log' '/home/ilp/logs/ilp.log'
breaks "the log for the search is not JSON" docker-compose.yml "$tests/compose-file.bats" \
  'LOGGING_STRUCTURED_FORMAT_FILE: ecs' 'LOGGING_STRUCTURED_FORMAT_FILE: ""'
breaks "a return deploys a version although the migrations have changed since" earlier-image.sh "$tests/earlier-image.bats" \
  '  if [[ "${KEEP_MIGRATIONS:-}" != true ]]; then' '  if false; then'
breaks "any value of the second field counts as the agreement of the owner" earlier-image.sh "$tests/earlier-image.bats" \
  '[[ "${KEEP_MIGRATIONS:-}" != true ]]' '[[ -z "${KEEP_MIGRATIONS:-}" ]]'
breaks "an empty second field counts as the agreement of the owner" earlier-image.sh "$tests/earlier-image.bats" \
  '[[ "${KEEP_MIGRATIONS:-}" != true ]]' '[[ "${KEEP_MIGRATIONS:-true}" != true ]]'
breaks "a return without its second field counts as agreed to" earlier-image.sh "$tests/earlier-image.bats" \
  '[[ "${KEEP_MIGRATIONS:-}" != true ]]' '[[ "${KEEP_MIGRATIONS-true}" != true ]]'
breaks "a version older than the first one is taken" earlier-image.sh "$tests/earlier-image.bats" \
  'if ! git merge-base --is-ancestor "refs/tags/$oldest" "$commit"; then' 'if false; then'
breaks "the first version itself is refused" earlier-image.sh "$tests/earlier-image.bats" \
  '"refs/tags/$oldest" "$commit"; then' '"refs/tags/$oldest" "$commit^"; then'
breaks "a return goes on although develop has moved on since the form was sent" earlier-image.sh "$tests/earlier-image.bats" \
  '[[ "$tip" != "$GITHUB_SHA" ]]' 'false'
breaks "a return asks only its own copy where develop stands" earlier-image.sh "$tests/earlier-image.bats" \
  '$(git rev-parse FETCH_HEAD)' '$(git rev-parse HEAD)'
breaks "a return goes on when GitHub does not say where develop stands" earlier-image.sh "$tests/earlier-image.bats" \
  'if ! git fetch --quiet --no-tags origin refs/heads/develop; then' 'git fetch --quiet --no-tags origin refs/heads/develop || git fetch --quiet . HEAD
if false; then'
breaks "the migrations that the database keeps are not named" earlier-image.sh "$tests/earlier-image.bats" \
  '  echo "$unknown"
' ''
breaks "the migrations are compared with the version itself" earlier-image.sh "$tests/earlier-image.bats" \
  '"$commit..$GITHUB_SHA"' '"$commit..$commit"'
breaks "a migration that was taken away again is not named" earlier-image.sh "$tests/earlier-image.bats" \
  'git log --first-parent --no-renames --format= --name-only "$commit..$GITHUB_SHA"' 'git diff --no-renames --name-only "$commit" "$GITHUB_SHA"'
breaks "a migration that two commits touched counts twice" earlier-image.sh "$tests/earlier-image.bats" \
  "'/^\$/d' | sort --unique)" "'/^\$/d')"
breaks "a migration that two commits before the version touched is called unknown to it" earlier-image.sh "$tests/earlier-image.bats" \
  "md' | sort --unique)" "md' | sort)"
breaks "every new file counts as a migration" earlier-image.sh "$tests/earlier-image.bats" \
  '"$commit..$GITHUB_SHA" -- "$changelog" ' '"$commit..$GITHUB_SHA" -- . '
breaks "a text next to the migrations counts as one" earlier-image.sh "$tests/earlier-image.bats" \
  "\"\$commit..\$GITHUB_SHA\" -- \"\$changelog\" ':(exclude)*.md'" '"$commit..$GITHUB_SHA" -- "$changelog"'
breaks "a migration that was taken away before the version is not named" earlier-image.sh "$tests/earlier-image.bats" \
  '"$newer" "$gone"' '"$newer"'
breaks "the migrations that the version itself has are named" earlier-image.sh "$tests/earlier-image.bats" \
  '<(echo "$known")' '/dev/null'
breaks "a file that joins the list of the migrations later is not noticed" earlier-image.sh "$tests/earlier-image.bats" \
  'changelog=src/main/resources/db/changelog' 'changelog=src/main/resources/db/changelog/migrations'
breaks "the list of the migrations is looked for in a folder that the application does not have" earlier-image.sh "$tests/earlier-image.bats" \
  'changelog=src/main/resources/db/changelog' 'changelog=src/main/resources/db/changes'
breaks "a renamed migration counts once" earlier-image.sh "$tests/earlier-image.bats" \
  'newer=$(git log --first-parent --no-renames' 'newer=$(git log --first-parent --find-renames'
breaks "a commit of a merged branch is taken for a version" earlier-image.sh "$tests/earlier-image.bats" \
  'git rev-list --first-parent' 'git rev-list'
breaks "a part of a commit is enough for a return" earlier-image.sh "$tests/earlier-image.bats" \
  '^[0-9a-f]{40}$' '^[0-9a-f]{7,40}$'
breaks "any tag that starts like a version is one" earlier-image.sh "$tests/earlier-image.bats" \
  '^v[0-9]+\.[0-9]+\.[0-9]+$' '^v[0-9]+\.[0-9]+\.[0-9]+'
breaks "a branch with the name of a version is taken for the version" earlier-image.sh "$tests/earlier-image.bats" \
  '"refs/tags/$version^{commit}"' '"$version^{commit}"'
breaks "an unclear answer of the registry is called a missing image" earlier-image.sh "$tests/earlier-image.bats" \
  '[[ "$status" -eq 2 ]]' '[[ "$status" -ne 0 ]]'
breaks "the number of the migrations is written only after the agreement" earlier-image.sh "$tests/earlier-image.bats" \
  'echo "migrations=$count" >> "$GITHUB_OUTPUT"' ':'
breaks "a return gets only the last commit of develop" return.yml "$tests/earlier-image.bats" \
  '          fetch-depth: 0' '          fetch-depth: 1'
breaks "a return can run next to a deployment" return.yml "$tests/earlier-image.bats" \
  'group: deploy-develop' 'group: return'
breaks "a return takes the place of the deployment that waits" return.yml "$tests/earlier-image.bats" \
  '      queue: max
' ''
breaks "a deployment takes the place of the return that waits" checks.yml "$tests/earlier-image.bats" \
  '      group: deploy-develop
      cancel-in-progress: false
      queue: max
' '      group: deploy-develop
      cancel-in-progress: false
'
breaks "a return does not ask Render when the server already names the version" return.yml "$tests/earlier-image.bats" \
  '          ASK_ALWAYS: true
' ''
breaks "the running version is taken for the end of another deployment" deploy.sh "$tests/deploy.bats" \
  '[[ "${ASK_ALWAYS:-}" != true ]] && ' ''
breaks "the end of the 20 minutes is not told to the summary" deploy.sh "$tests/deploy.bats" \
  '    echo "late=true" >> "$GITHUB_OUTPUT"
' ''
breaks "an answer after the 20 minutes is not told to the summary" deploy.sh "$tests/deploy.bats" \
  'the tag develop stays."
  echo "late=true" >> "$GITHUB_OUTPUT"
' 'the tag develop stays."
'
breaks "a clock that fails during the wait counts as an answer of the new version" deploy.sh "$tests/deploy.bats" \
  '  now=$(date +%s)
  left=$((deadline - now))
  if' '  left=$((deadline - $(date +%s)))
  if'
breaks "a command of the deployment that fails without a word is not named" deploy.sh "$tests/deploy.bats" \
  "trap 'echo \"A command of deploy.sh failed, in the line \$LINENO: \$BASH_COMMAND\"' ERR
" ''
breaks "every failure of the wait is called the end of the 20 minutes" RunSummary.java "$tests/run-summary.bats" \
  '"true".equals(System.getenv("LATE"))' 'true'
breaks "the summary of a return does not get the end of the 20 minutes" return.yml "$tests/earlier-image.bats" \
  '          LATE: ${{ steps.deploy.outputs.late }}
' ''
breaks "a command of the local environment that fails without a word leaves the summary without a reason" local-environment.sh "$tests/local-environment.bats" \
  "trap 'stop \"A command of local-environment.sh failed, in the line \$LINENO\" \": \$BASH_COMMAND\"' ERR
" ''
breaks "a clock that fails during the wait counts as a healthy server" local-environment.sh "$tests/local-environment.bats" \
  '  now=$(date +%s)
  left=$((deadline - now))
  if ((left <= 0)); then
    echo' '  left=$((deadline - $(date +%s)))
  if ((left <= 0)); then
    echo'
breaks "a clock that fails is called a list that GitHub did not give" take-logs.sh "$tests/pipeline-logs.bats" \
  '  now=$(date +%s) || return 1
  left=$((deadline - now))' '  left=$((deadline - $(date +%s)))'
breaks "a summary loses a value whose name another summary has too" checks.yml "$tests/workflow.bats" \
  '          BUILD: ${{ steps.build.outcome }}
          BUILD_SECONDS:' '          BUILD_SECONDS:'
breaks "a clock that fails counts as logs that were sent" send-logs.sh "$tests/pipeline-logs.bats" \
  '  now=$(date +%s)
  left=$((deadline - now))' '  left=$((deadline - $(date +%s)))'
breaks "the logs are always taken from the back end" take-logs.sh "$tests/pipeline-logs.bats" \
  '/repos/$GITHUB_REPOSITORY/actions' '/repos/samitova-ekaterina/ilp-backend/actions'
breaks "the logs always go under the name of the back end" send-logs.sh "$tests/pipeline-logs.bats" \
  '--arg repository "${GITHUB_REPOSITORY#*/}"' '--arg repository ilp-backend'
breaks "the message always names the back end" write-to-teams.sh "$tests/teams-message.bats" \
  '--arg repository "$GITHUB_REPOSITORY"' '--arg repository samitova-ekaterina/ilp-backend'
breaks "the scripts of the logs come from another commit than their workflow" send-logs.yml "$tests/pipeline-logs.bats" \
  '          ref: ${{ job.workflow_sha }}
          persist-credentials: false
      - name: Take' '          persist-credentials: false
      - name: Take'
breaks "the script of the message comes from another commit than its workflow" send-logs.yml "$tests/pipeline-logs.bats" \
  '          ref: ${{ job.workflow_sha }}
          persist-credentials: false
      - name: Write' '          persist-credentials: false
      - name: Write'
breaks "a return leaves the environment that only develop may use" return.yml "$tests/earlier-image.bats" \
  'name: deployed' 'name: return'
breaks "a return moves the tag develop before the version answers" return.yml "$tests/earlier-image.bats" \
  'id: deploy
' 'id: deploy
        continue-on-error: true
'
breaks "a return agrees to the migrations by itself" return.yml "$tests/earlier-image.bats" \
  '        default: false' '        default: true'
breaks "the summary of a return calls the version a newer one" RunSummary.java "$tests/run-summary.bats" \
  'deployed("an earlier commit of develop")' 'deployed("a newer commit of develop")'
breaks "the summary of a return leaves out whether the owner has agreed" RunSummary.java "$tests/run-summary.bats" \
  '"agreed to" : "not agreed to"' '"agreed to" : "agreed to"'
breaks "the number of the migrations that got lost is called not counted" RunSummary.java "$tests/run-summary.bats" \
  'return chosen ? NO_RESULT : "not counted";' 'return "not counted";'
breaks "a number of the migrations below zero is taken" RunSummary.java "$tests/run-summary.bats" \
  'count.matches("\\d+")' 'count.matches("-?\\d+")'
breaks "a return that nobody has agreed to is called a good one" RunSummary.java "$tests/run-summary.bats" \
  'if (chosen && !agreed) {' 'if (false) {'
# A command that fails without a word: its missing answer must not pass for a right one, and the log must name it.
breaks "a list of the migrations that broke off is taken for a whole one" earlier-image.sh "$tests/earlier-image.bats" \
  'set -euo pipefail' 'set -eu'
breaks "the files of the version are read where Bash passes over a failure" earlier-image.sh "$tests/earlier-image.bats" \
  'gone=$(comm -23 <(echo "$before") <(echo "$known"))' 'gone=$(comm -23 <(echo "$before") <(git ls-tree -r --name-only "$commit" -- "$changelog" | sort))'
breaks "the files before the version are sorted where Bash passes over a failure" earlier-image.sh "$tests/earlier-image.bats" \
  'gone=$(comm -23 <(echo "$before") <(echo "$known"))' 'gone=$(comm -23 <(sort <<< "$before") <(echo "$known"))'
breaks "a git that fails is called a develop that has moved on" earlier-image.sh "$tests/earlier-image.bats" \
  'tip=$(git rev-parse FETCH_HEAD)
if [[ "$tip" != "$GITHUB_SHA" ]]; then' 'if [[ "$(git rev-parse FETCH_HEAD)" != "$GITHUB_SHA" ]]; then'
breaks "a command of the return that fails without a word is not named" earlier-image.sh "$tests/earlier-image.bats" \
  "trap 'echo \"A command of earlier-image.sh failed, in the line \$LINENO: \$BASH_COMMAND\"' ERR
" ''
breaks "an empty answer about the newest image lets an older one take its place" choose-image.sh "$tests/choose-image.bats" \
  "found=false) ;;" "found=false | '') ;;"
breaks "any answer but yes about the newest image lets an older one take its place" choose-image.sh "$tests/choose-image.bats" \
  'found=false) ;;
    *)' 'found=*) ;;
    *)'
breaks "an answer about the newest image that cannot be read lets an older one take its place" choose-image.sh "$tests/choose-image.bats" \
  'found=$(cat "$answer")' 'found=$(cat "$answer") || found=found=false'
breaks "a command of the choice that fails without a word is not named" choose-image.sh "$tests/choose-image.bats" \
  "trap 'echo \"A command of choose-image.sh failed, in the line \$LINENO: \$BASH_COMMAND\"' ERR
" ''
breaks "a request that Render has accepted is told to the summary only with its number" deploy.sh "$tests/deploy.bats" \
  '  echo "deploy=requested" >> "$GITHUB_OUTPUT"' '  jq -r .deploy <<< "$answer" > /dev/null; echo "deploy=requested" >> "$GITHUB_OUTPUT"'
breaks "an answer of Render that was cut counts as accepted" deploy.sh "$tests/deploy.bats" \
  'set -euo pipefail' 'set -eu'
breaks "an answer of the local server that was cut counts as whole" local-environment.sh "$tests/local-environment.bats" \
  'set -euo pipefail' 'set -eu'
breaks "an answer of SonarQube Cloud that was cut counts as whole" new-issues.sh "$tests/new-issues.bats" \
  'set -Eeuo pipefail' 'set -Eeu'
breaks "a command of a function that fails without a word is not named" new-issues.sh "$tests/new-issues.bats" \
  'set -Eeuo pipefail' 'set -euo pipefail'
breaks "a command of the new issues that fails without a word is not named" new-issues.sh "$tests/new-issues.bats" \
  "trap 'echo \"A command of new-issues.sh failed, in the line \$LINENO: \$BASH_COMMAND\"' ERR
" ''
breaks "a command of the publishing that fails without a word is not named" publish-image.sh "$tests/publish-image.bats" \
  "trap 'echo \"A command of publish-image.sh failed, in the line \$LINENO: \$BASH_COMMAND\"' ERR
" ''
breaks "a command of the lookup that fails without a word is not named" find-image.sh "$tests/find-image.bats" \
  "trap 'echo \"A command of find-image.sh failed, in the line \$LINENO: \$BASH_COMMAND\"' ERR
" ''
breaks "a command of the taking of the images that fails without a word is not named" pull-images.sh "$tests/pull-images.bats" \
  "trap 'echo \"A command of pull-images.sh failed, in the line \$LINENO: \$BASH_COMMAND\"' ERR
" ''
breaks "a command of the comparison with README that fails without a word is not named" check-readme.sh "$tests/compose-file.bats" \
  "trap 'echo \"A command of check-readme.sh failed, in the line \$LINENO: \$BASH_COMMAND\"' ERR
" ''
breaks "a README that is not read whole is compared" check-readme.sh "$tests/compose-file.bats" \
  'set -euo pipefail' 'set -eu'
breaks "a command that fails without a word before the changed files are read is not named" changed-files.sh "$tests/changed-files.bats" \
  "trap 'echo \"A command of changed-files.sh failed, in the line \$LINENO: \$BASH_COMMAND\"' ERR
" ''
breaks "a count of the lines that fails after the last part counts as sent" send-logs.sh "$tests/pipeline-logs.bats" \
  '  sent=$((sent + lines))' '  sent=$((sent + $(wc -l < "$part")))'
breaks "a command of the sending that fails without a word is not named" send-logs.sh "$tests/pipeline-logs.bats" \
  "trap 'echo \"A command of send-logs.sh failed, in the line \$LINENO: \$BASH_COMMAND. Lines that the storage has taken: \$sent.\"' ERR
" ''
breaks "a failure of the sending does not say what the storage has taken" send-logs.sh "$tests/pipeline-logs.bats" \
  ' Lines that the storage has taken: $sent."' '"'
breaks "a clock that fails before a pause ends the tries to take a log" take-logs.sh "$tests/pipeline-logs.bats" \
  'now=$(date +%s) || now=0' 'now=$(date +%s) || return 1'
breaks "a command of the taking that fails without a word is not named" take-logs.sh "$tests/pipeline-logs.bats" \
  "trap 'echo \"A command of take-logs.sh failed, in the line \$LINENO: \$BASH_COMMAND\"' ERR
" ''
breaks "a clock that fails leaves time for one more message to Teams" write-to-teams.sh "$tests/teams-message.bats" \
  '  now=$(date +%s) || return 1
  ((now + $1 <= deadline))' '  (($(date +%s) + $1 <= deadline))'
breaks "a command of the message that fails without a word is not named" write-to-teams.sh "$tests/teams-message.bats" \
  "trap 'echo \"A command of write-to-teams.sh failed, in the line \$LINENO: \$BASH_COMMAND\"' ERR
" ''
breaks "a vulnerability is told without its name when the name cannot be read" critical-libraries.sh "$tests/critical-libraries.bats" \
  'set -euo pipefail' 'set -eu'
breaks "a command of the libraries that fails without a word is not named" critical-libraries.sh "$tests/critical-libraries.bats" \
  "trap 'echo \"A command of critical-libraries.sh failed, in the line \$LINENO: \$BASH_COMMAND\"' ERR
" ''
breaks "a decision about the .md files that cannot be read is taken for the other one" all-checks.sh "$tests/all-checks.bats" \
  $'<<< "$RESULTS")\nif [[ "$markdown_only"' $'<<< "$RESULTS") || markdown_only=""\nif [[ "$markdown_only"'
breaks "a command of the last check that fails without a word is not named" all-checks.sh "$tests/all-checks.bats" \
  "trap 'echo \"A command of all-checks.sh failed, in the line \$LINENO: \$BASH_COMMAND\"' ERR
" ''
breaks "a command goes back into a condition" take-logs.sh "$tests/workflow.bats" \
  '  now=$(date +%s) || now=0
  if (($1 >= 6 || now + 10 >= deadline)); then' '  if (($1 >= 6 || $(date +%s) + 10 >= deadline)); then'
breaks "a command goes back into the text of another one" send-logs.sh "$tests/workflow.bats" \
  'the storage has taken: $sent of $all, the others' 'the storage has taken: $sent of $(wc -l < "$work/values"), the others'
breaks "a chain has no pipefail" new-issues.sh "$tests/workflow.bats" \
  'set -Eeuo pipefail' 'set -Eeu'
breaks "the summary of a deployment guesses that the other commit is a newer one" RunSummary.java "$tests/run-summary.bats" \
  'deployed("another commit of develop")' 'deployed("a newer commit of develop")'
# The end of the list.

wait
for ((number = 1; number <= copies; number++)); do
  cat "$work/$number.log"
  case "$(cat "$work/$number.end" 2> /dev/null || true)" in
    caught) caught=$((caught + 1)) ;;
    missed) ;;
    unchecked) unchecked=$((unchecked + 1)) ;;
    *)
      unchecked=$((unchecked + 1))
      echo "Broken copy number $number: NOT CHECKED, its check broke off."
      ;;
  esac
done

if [[ "$parts" -gt 1 ]]; then echo "This is the part $part of $parts; the copies of all parts: $all."; fi
# A copy that is not checked is not a success either: the job fails until every copy is caught.
if [[ "$unchecked" -gt 0 ]]; then
  echo "Broken copies caught by the tests: $caught of $copies; not checked: $unchecked."
else
  echo "Broken copies caught by the tests: $caught of $copies."
fi
if [[ -n "${GITHUB_OUTPUT:-}" ]]; then
  {
    echo "part=$part of $parts"
    echo "copies=$copies"
    echo "caught=$caught"
    echo "unchecked=$unchecked"
  } >> "$GITHUB_OUTPUT"
fi
[[ "$caught" -eq "$copies" ]]
