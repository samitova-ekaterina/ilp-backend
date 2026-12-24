#!/usr/bin/env bash
# Breaks copies of the scripts, of RunSummary.java, of the workflows and of the Compose file on purpose, one mistake per copy, and checks that the tests fail on every broken copy.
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
compose="$tests/../../docker-compose.yml"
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
  local number="$1" name="$2" script="$3" files="$4" old="$5" new="$6" copy content without out failed planned ran original run_files
  # Each copy has a folder of its own with the other scripts next to it: the scripts source the shared rules and the lookup.
  mkdir "$work/$number"
  cp "$scripts"/*.sh "$scripts/RunSummary.java" "$workflow" "$logs_workflow" "$compose" "$work/$number/"
  original="$scripts/$script"
  if [[ "$script" = *.yml ]]; then original="$tests/../workflows/$script"; fi
  if [[ "$script" = docker-compose.yml ]]; then original="$compose"; fi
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
    NEW_ISSUES="$work/$number/new-issues.sh" PULL_IMAGES="$work/$number/pull-images.sh" \
    CRITICAL_LIBRARIES="$work/$number/critical-libraries.sh" RUN_SUMMARY="$work/$number/RunSummary.java" \
    LOCAL_ENVIRONMENT="$work/$number/local-environment.sh" COMPOSE="$work/$number/docker-compose.yml" \
    TAKE_LOGS="$work/$number/take-logs.sh" SEND_LOGS="$work/$number/send-logs.sh" \
    WORKFLOW="$work/$number/checks.yml" LOGS_WORKFLOW="$work/$number/send-logs.yml" \
    bats --formatter tap "${run_files[@]}" 2>&1) || true
  # Only the failures of the tests themselves count: a test file that could not be prepared or closed is not a catch.
  failed=$(grep '^not ok ' <<< "$out" | grep -c -v -e 'setup_file failed' -e 'teardown_file failed' || true)
  # bats announces the number of the tests first; a copy is checked only when every announced test has run.
  planned=$(sed -n 's/^1\.\.\([0-9][0-9]*\)$/\1/p' <<< "$out" | head -n 1)
  ran=$(grep -E '^(ok|not ok) ' <<< "$out" | grep -c -v -e 'setup_file failed' -e 'teardown_file failed' || true)
  if [[ -z "$planned" || "$planned" -eq 0 || "$ran" -ne "$planned" ]]; then
    ends "$number" unchecked
    echo "Broken copy '$name': NOT CHECKED, its tests did not run to the end: $ran of ${planned:-an unknown number} ran, $failed of them failed. The output of bats follows."
    echo "$out"
  elif [[ "$failed" -gt 0 ]]; then
    ends "$number" caught
    echo "Broken copy '$name': caught. Tests that failed on it: $failed"
    grep '^not ok ' <<< "$out" | sed 's/^not ok [0-9]* /  - /'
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
  'git fetch --quiet --no-tags --depth="$limit" origin develop' 'git fetch --quiet --no-tags --depth="$limit" origin develop || true'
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
  'if names_commit "$ask_seconds"; then' 'if false; then'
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
  'run: ./gradlew pitest' 'run: ./gradlew pitest | tee pitest.log'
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
  'PARTS: 3' 'PARTS: 4'
breaks "two machines take the same part of the broken copies" checks.yml "$tests/workflow.bats" \
  'part: [1, 2, 3]' 'part: [1, 2, 2]'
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
  '[[ "$critical" -eq 0 ]]' 'true'
breaks "a report without the libraries passes" critical-libraries.sh "$tests/critical-libraries.bats" \
  'if [[ "$libraries" -lt 50 ]]; then' 'if false; then'
breaks "the vulnerabilities are not named" critical-libraries.sh "$tests/critical-libraries.bats" \
  'if [[ -n "$names" ]]; then' 'names=""; if false; then'

# The logs of a run for the separate storage.
breaks "a log that GitHub does not give passes" take-logs.sh "$tests/pipeline-logs.bats" \
  'if [[ "${#wanted[@]}" -gt 0 || "$taken" -eq 0 ]]; then exit 1; fi' 'if [[ "$taken" -eq 0 ]]; then exit 1; fi'
breaks "a run without a single log passes" take-logs.sh "$tests/pipeline-logs.bats" \
  'if [[ "${#wanted[@]}" -gt 0 || "$taken" -eq 0 ]]; then exit 1; fi' 'if [[ "${#wanted[@]}" -gt 0 ]]; then exit 1; fi'
breaks "a list of the jobs that is cut is taken as whole" take-logs.sh "$tests/pipeline-logs.bats" \
  ' and .[0].total_count == (.[0].jobs | length)' ''
breaks "the beginning of a log that was not given stays" take-logs.sh "$tests/pipeline-logs.bats" \
  '  rm -f "$2"' '  :'
breaks "a skipped job is asked for its log" take-logs.sh "$tests/pipeline-logs.bats" \
  '.conclusion != "skipped" and' 'true and'
breaks "a job that never started is asked for its log" take-logs.sh "$tests/pipeline-logs.bats" \
  '((.steps // []) | length) > 0' 'true'
breaks "a job that ended before its first step is not named" take-logs.sh "$tests/pipeline-logs.bats" \
  'select((.steps // []) == [] and' 'select(false and'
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
  '  sent=$((sent + $(wc -l < "$part")))' '  sent=$((sent + $(wc -l < "$part"))); break'
breaks "a refusal of the storage counts as sent" send-logs.sh "$tests/pipeline-logs.bats" \
  '|| [[ "$code" != 204 ]]; then' '|| false; then'
breaks "a log without any time is lost without a word" send-logs.sh "$tests/pipeline-logs.bats" \
  'if [[ "$lost" -gt 0 ]]; then exit 1; fi' ''
breaks "a log without any text is lost without a word" send-logs.sh "$tests/pipeline-logs.bats" \
  'if [[ ! -s "$work/one" ]]; then' 'if false; then'
breaks "a try has no end when the time is over" take-logs.sh "$tests/pipeline-logs.bats" \
  'if ((left > 0)) && code=' 'if code='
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
  '"$code" = 200 && -s "$2" ]]' '"$code" = 200 ]]'
breaks "every job is said to have succeeded" send-logs.sh "$tests/pipeline-logs.bats" \
  'about: {job_name: $name, conclusion: $conclusion' 'about: {job_name: $name, conclusion: "success"'
breaks "the scripts of the finished run stand next to the key" send-logs.yml "$tests/pipeline-logs.bats" \
  '          persist-credentials: false' '          ref: ${{ github.event.workflow_run.head_sha }}'
breaks "any branch may read the key of the logs" send-logs.yml "$tests/pipeline-logs.bats" \
  '      name: logs' '      name: other'
breaks "every run goes to one stream" send-logs.sh "$tests/pipeline-logs.bats" \
  'run: $run, attempt: $attempt}, values' 'attempt: $attempt}, values'
breaks "the logs of a fork are sent" send-logs.yml "$tests/pipeline-logs.bats" \
  'github.event.workflow_run.head_repository.full_name == github.repository' 'true'
breaks "every step gets the key of the logs" send-logs.yml "$tests/pipeline-logs.bats" \
  '      ATTEMPT: ${{ github.event.workflow_run.run_attempt }}' '      LOGS_KEY: ${{ secrets.GRAFANA_LOGS_KEY }}'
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
  'if ! set_of_services up --detach --pull never; then' 'if ! set_of_services up --detach --pull never && false; then'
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
  'condition: service_healthy' 'condition: service_started'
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
breaks "the summary calls a wrong answer about the languages not asked" RunSummary.java "$tests/run-summary.bats" \
  ': "not the expected one: the log says why"' ': "not asked"'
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
breaks "the summary calls a cancelled check a wrong answer" RunSummary.java "$tests/run-summary.bats" \
  'return "cancelled".equals(System.getenv("CHECK")) ? "cancelled" : "not the' 'return false ? "cancelled" : "not the'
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
  $'unset COMPOSE_ENV_FILES\n' ''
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
breaks "a part of a log counts as the log" take-logs.sh "$tests/pipeline-logs.bats" \
  '"$code" = 200 && ' ''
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
  'return "cancelled".equals(System.getenv("DEPLOY")) &&' 'return false &&'
breaks "an empty number of the list is passed over" new-issues.sh "$tests/new-issues.bats" \
  ' and ((has("total") | not) or .total != null)' ''
breaks "the volume of the files cannot be written to" docker-compose.yml "$tests/compose-file.bats" \
  $'      - files:/home/ilp/files\n' $'      - files:/home/ilp/files:ro\n'
breaks "the server starts also without the database" docker-compose.yml "$tests/compose-file.bats" \
  '        condition: service_healthy' $'        condition: service_healthy\n        required: false'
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
