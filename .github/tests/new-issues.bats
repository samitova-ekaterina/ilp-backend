#!/usr/bin/env bats
# The check of the new issues of a pull request, with a fake curl that plays SonarQube Cloud.

setup() {
  load helpers
  prepare_step
  use_fake_curl
  export PROJECT=the_project PULL_REQUEST=7
  measures_of 7 0
  issues_are 0
}

teardown() { check_fake_commands; }

# measures_of <pull request> <number>: the service knows the pull request and counts its new issues.
measures_of() {
  printf '{"component":{"key":"the_project","measures":[{"metric":"new_violations","periods":[{"index":1,"value":"%s"}]}],"pullRequest":"%s"}}' \
    "$2" "$1" > "$FAKE_DOCKER/sonar-measures"
}

# issues_are <number> [<issue>...]: the list of the open issues.
issues_are() {
  local total="$1" list
  shift
  list=$(IFS=,; echo "$*")
  printf '{"total":%s,"paging":{"pageIndex":1,"pageSize":100,"total":%s},"issues":[%s]}' "$total" "$total" "$list" > "$FAKE_DOCKER/sonar-issues"
}

issue() { jq -n -c --arg message "$1" '{severity: "MAJOR", rule: "java:S106", component: "the_project:src/main/java/A.java", line: 12, message: $message}'; }

@test "a pull request without new issues passes, and the number goes to the summary" {
  run bash "$NEW_ISSUES"
  assert_success
  assert_output "SonarQube Cloud found no new issues in the pull request 7."
  assert_equal "$(step_output)" "issues=0"
  assert_equal "$(curl_calls 'GET https://sonarcloud.io/')" 2
}

@test "new issues fail the pull request, each with its rule, file, line and message" {
  measures_of 7 2
  issues_are 2 "$(issue 'Replace this use of System.out.')" '{"rule":"java:S1128","component":"the_project:src/B.java","message":"Remove it."}'
  run bash "$NEW_ISSUES"
  assert_failure
  assert_line "- MAJOR, java:S106, src/main/java/A.java:12: Replace this use of System.out."
  assert_line "- no severity, java:S1128, src/B.java:whole file: Remove it."
  assert_line --partial "Listed above: 2 of 2."
  assert_line --partial "https://sonarcloud.io/project/issues?id=the_project&pullRequest=7&resolved=false"
  assert_equal "$(step_output)" "issues=2"
}

@test "issues only in the list fail the pull request" {
  issues_are 1 "$(issue text)"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_equal "$(step_output)" "issues=1"
}

@test "issues only in the number of the service fail the pull request" {
  measures_of 7 3
  run bash "$NEW_ISSUES"
  assert_failure
  assert_line --partial "Listed above: 0 of 3."
  assert_equal "$(step_output)" "issues=3"
}

@test "a pull request whose new issues the service did not count fails the check" {
  for measures in '[]' 'null' '[{"metric":"new_violations"}]' '[{"metric":"new_violations","periods":[{"index":1,"value":"many"}]}]'; do
    printf '{"component":{"key":"the_project","measures":%s,"pullRequest":"7"}}' "$measures" > "$FAKE_DOCKER/sonar-measures"
    run bash "$NEW_ISSUES"
    assert_failure
    assert_output --partial "did not count the new issues"
  done
  assert_equal "$(step_output)" ""
}

@test "a cut first answer is asked for again, and its beginning is not mixed with the next one" {
  printf '{"component":{"key"' > "$FAKE_DOCKER/sonar-measures-first"
  echo 18 > "$FAKE_DOCKER/sonar-measures-first.code"
  run bash "$NEW_ISSUES"
  assert_success
  assert_equal "$(curl_calls 'GET https://sonarcloud.io/api/measures/')" 2
  assert_equal "$(cat "$FAKE_DOCKER/sleeps")" 15
}

@test "a page instead of JSON is asked for again" {
  echo '<html></html>' > "$FAKE_DOCKER/sonar-measures-first"
  echo 0 > "$FAKE_DOCKER/sonar-measures-first.code"
  run bash "$NEW_ISSUES"
  assert_success
  assert_equal "$(pauses)" 1
}

@test "every question goes only by HTTPS, fails on an error status and waits at most 30 seconds" {
  run bash "$NEW_ISSUES"
  assert_success
  assert_equal "$(grep -c -F -e '--proto =https --silent --show-error --fail --max-time 30 https://' "$FAKE_DOCKER/curl-arguments")" 2
}

@test "the service answers about another pull request: the check fails" {
  measures_of 8 0
  run bash "$NEW_ISSUES"
  assert_failure
  assert_output "SonarQube Cloud did not show the pull request 7; whether it has new issues is not known."
  assert_equal "$(step_output)" ""
}

@test "the service answers without a pull request: the check fails" {
  echo '{"component":{"key":"the_project","measures":[]}}' > "$FAKE_DOCKER/sonar-measures"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_equal "$(step_output)" ""
}

@test "a refusal of the first question fails the check" {
  echo 22 > "$FAKE_DOCKER/sonar-measures.code"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_output --partial "did not show the pull request 7"
  assert_equal "$(curl_calls GET)" 5
  assert_equal "$(pauses)" 4
}

@test "a refusal of the list fails the check" {
  echo 22 > "$FAKE_DOCKER/sonar-issues.code"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_output --partial "did not give the list of the issues"
}

@test "an answer with text after the JSON fails the check" {
  echo 'an error' >> "$FAKE_DOCKER/sonar-issues"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_output --partial "did not give the list of the issues"
}

@test "two JSON objects in one answer fail the check" {
  echo '{}' >> "$FAKE_DOCKER/sonar-issues"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_output --partial "did not give the list of the issues"
}

@test "a list without the number of the issues fails the check" {
  echo '{"issues":[]}' > "$FAKE_DOCKER/sonar-issues"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_output --partial "has no number of them"
}

@test "a message of an issue gives no command to the runner" {
  measures_of 7 1
  issues_are 1 "$(issue $'first\n::error::second ##[error]third')"
  run bash "$NEW_ISSUES"
  assert_failure
  refute_line --regexp '^[[:space:]]*::'
  refute_output --partial '##['
  assert_line --partial "first ::error::second ## [error]third"
}

@test "a missing or wrong number of the pull request or name of the project fails the check before any question" {
  for number in "" 7x "7&pullRequest=8"; do
    PULL_REQUEST="$number" run bash "$NEW_ISSUES"
    assert_failure
  done
  PROJECT="the_project&x=1" run bash "$NEW_ISSUES"
  assert_failure
  assert_equal "$(curl_calls GET)" 0
}

@test "a missing project fails the check before any question" {
  unset PROJECT
  run bash "$NEW_ISSUES"
  assert_failure
  assert_equal "$(curl_calls GET)" 0
}

@test "the workflow runs the check after the analysis of a pull request, also after a negative verdict" {
  local step
  step=$(awk '/^      - name: / { step = "" } { step = step $0 "\n" } /run: bash .github\/scripts\/new-issues.sh$/ { print step }' \
    "$BATS_TEST_DIRNAME/../workflows/checks.yml")
  assert_regex "$step" "id: new-issues"
  assert_regex "$step" "github.event_name == 'pull_request' && \(steps.analysis.outcome == 'success' \|\| steps.analysis.outcome == 'failure'\)"
  assert_regex "$step" "PULL_REQUEST: .{3} github.event.pull_request.number"
}
