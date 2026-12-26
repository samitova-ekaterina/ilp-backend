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
  assert_output "SonarQube Cloud found no new issues in its last analysis of the pull request 7."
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

@test "a command that fails without a word is named, also in a function, and no number goes to the summary before it is whole" {
  local number
  measures_of 7 2
  issues_are 2 "$(issue one)" "$(issue two)"
  # jq reads with -r the number of the measure, the number of the list, the length of the list and then the issues themselves.
  for number in 1 2 3 4; do
    : > "$GITHUB_OUTPUT"
    run_failing jq "$number" '-r*' "$NEW_ISSUES"
    assert_named new-issues.sh
    assert_equal "$(step_output)" ""
  done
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
  for measures in '[]' 'null' '[{"metric":"new_violations"}]' '[{"metric":"new_violations","periods":[{"index":1,"value":"many"}]}]' \
    '[{"metric":"new_violations","value":"-1"}]' '[{"metric":"new_violations","value":"08"}]' '[{"metric":"new_violations","value":1.5}]' \
    '[{"metric":"new_violations","value":"99999999999999999999"}]' '[{"metric":"new_violations","value":""}]' '[{"metric":"new_violations","value":[]}]'; do
    printf '{"component":{"key":"the_project","measures":%s,"pullRequest":"7"}}' "$measures" > "$FAKE_DOCKER/sonar-measures"
    run bash "$NEW_ISSUES"
    assert_failure
    assert_line "SonarQube Cloud did not give the count of the new issues."
  done
  assert_equal "$(step_output)" ""
}

@test "a count is missing, but the list has an issue: the check fails and still shows the issue" {
  echo '{"component":{"key":"the_project","measures":[],"pullRequest":"7"}}' > "$FAKE_DOCKER/sonar-measures"
  issues_are 1 "$(issue text)"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_line "- MAJOR, java:S106, src/main/java/A.java:12: text"
  assert_line --partial "https://sonarcloud.io/project/issues?id=the_project&pullRequest=7&resolved=false"
  assert_line "SonarQube Cloud did not give the count of the new issues."
  assert_equal "$(step_output)" "issues=at least 1"
}

@test "the list has an issue, but no number of them: the check fails and still shows the issue" {
  measures_of 7 1
  printf '{"issues":[%s]}' "$(issue text)" > "$FAKE_DOCKER/sonar-issues"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_line "- MAJOR, java:S106, src/main/java/A.java:12: text"
  assert_line --partial "https://sonarcloud.io/project/issues?id=the_project&pullRequest=7&resolved=false"
  assert_line "SonarQube Cloud did not give the number of the issues in the list."
  assert_equal "$(step_output)" "issues=at least 1"
}

@test "the list is refused, but the service counted issues: the check fails and still says how many" {
  measures_of 7 3
  echo 22 > "$FAKE_DOCKER/sonar-issues.code"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_line --partial "by SonarQube Cloud: 3."
  assert_line --partial "Listed above: 0 of 3."
  assert_line "SonarQube Cloud did not give the list of the issues."
  assert_equal "$(step_output)" "issues=at least 3"
}

@test "an issue in the list fails the pull request although both numbers are zero" {
  issues_are 0 "$(issue text)"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_line "- MAJOR, java:S106, src/main/java/A.java:12: text"
  assert_equal "$(step_output)" "issues=1"
}

@test "every value of the count is read: the largest one counts" {
  for measures in '[{"metric":"new_violations","value":"0"},{"metric":"new_violations","value":"5"}]' \
    '[{"metric":"new_violations","periods":[{"index":1,"value":"0"},{"index":2,"value":"5"}]}]' \
    '[{"metric":"new_violations","periods":[{"index":1,"value":"0"}],"value":"5"}]' '[{"metric":"new_violations","period":{"value":"5"}}]' \
    '[{"metric":"coverage","value":"90.5"},{"metric":"new_violations","value":"5"}]'; do
    printf '{"component":{"key":"the_project","measures":%s,"pullRequest":"7"}}' "$measures" > "$FAKE_DOCKER/sonar-measures"
    : > "$GITHUB_OUTPUT"
    run bash "$NEW_ISSUES"
    assert_failure
    assert_equal "$(step_output)" "issues=5"
  done
}

@test "an empty text instead of a number of the list fails the check" {
  for answer in '{"total":"","paging":{"total":0},"issues":[]}' '{"total":0,"paging":{"total":""},"issues":[]}'; do
    echo "$answer" > "$FAKE_DOCKER/sonar-issues"
    run bash "$NEW_ISSUES"
    assert_failure
    assert_line "SonarQube Cloud did not give the number of the issues in the list."
  done
}

@test "each of the two numbers of the list fails the pull request alone" {
  for answer in '{"total":1,"paging":{"total":0},"issues":[]}' '{"total":0,"paging":{"total":1},"issues":[]}'; do
    echo "$answer" > "$FAKE_DOCKER/sonar-issues"
    : > "$GITHUB_OUTPUT"
    run bash "$NEW_ISSUES"
    assert_failure
    assert_equal "$(step_output)" "issues=1"
  done
}

@test "one number of the list is enough, and an empty list with it passes" {
  for answer in '{"total":0,"issues":[]}' '{"paging":{"total":0},"issues":[]}'; do
    echo "$answer" > "$FAKE_DOCKER/sonar-issues"
    run bash "$NEW_ISSUES"
    assert_success
  done
}

@test "a number of the list without the issues themselves fails the check" {
  for answer in '{"total":0}' '{"total":0,"issues":null}' '{"total":0,"issues":{}}'; do
    echo "$answer" > "$FAKE_DOCKER/sonar-issues"
    run bash "$NEW_ISSUES"
    assert_failure
    assert_line "SonarQube Cloud did not give the issues of the list."
  done
  assert_equal "$(step_output)" ""
}

@test "an issue of an unknown form is shown as it is" {
  measures_of 7 1
  issues_are 1 '"only text"'
  run bash "$NEW_ISSUES"
  assert_failure
  assert_line '- "only text"'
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
  assert_equal "$(grep -c -F -e '--proto =https --silent --show-error --fail --max-time 30 --write-out \n%{http_code} https://' "$FAKE_DOCKER/curl-arguments")" 2
}

@test "an answer with another code than 200 is no answer, also when curl calls it a success" {
  echo 302 > "$FAKE_DOCKER/sonar-issues.http"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_line "SonarQube Cloud did not give the list of the issues."
  assert_equal "$(step_output)" ""
  rm "$FAKE_DOCKER/sonar-issues.http"
  echo 302 > "$FAKE_DOCKER/sonar-measures.http"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_output --partial "did not show the pull request 7"
}

@test "numbers in a form in which they would be passed over fail the check, the usual forms do not" {
  local measures form
  for measures in \
    '[{"metric":"new_violations","periods":{"value":"1"},"value":"0"}]' \
    '{"single":{"metric":"new_violations","value":"0"}}' \
    '[{"metric":"new_violations","periods":["1"],"value":"0"}]' \
    '[{"metric":"new_violations","periods":[{"index":1}],"value":"0"}]' \
    '[{"metric":"new_violations","period":[{"value":"1"}],"value":"0"}]' \
    '[{"metric":"new_violations","period":{"index":1},"value":"0"}]' \
    '[{"value":"1"},{"metric":"new_violations","value":"0"}]' \
    '[{"metric":["new_violations"],"value":"1"},{"metric":"new_violations","value":"0"}]' \
    '[["new_violations","1"],{"metric":"new_violations","value":"0"}]' \
    '[{"metric":"","value":"1"},{"metric":"new_violations","value":"0"}]' \
    '[{"metric":"new_violations","value":"0"},{"metric":" ","value":"1"}]' \
    '[{"metric":"new_violations ","value":"1"},{"metric":"new_violations","value":"0"}]' \
    '[{"metric":"new_violations\\n","value":"1"},{"metric":"new_violations","value":"0"}]' \
    '[{"metric":"new_violations"},{"metric":"new_violations","value":"0"}]' \
    '[{"metric":"new_violations","value":"0"},{"metric":"new_violations","periods":[]}]' \
    '[{"metric":"new_violations","value":"0"},{"metric":"new_violations","value":null,"period":null,"periods":null}]'; do
    echo "{\"component\":{\"key\":\"the_project\",\"measures\":$measures,\"pullRequest\":\"7\"}}" > "$FAKE_DOCKER/sonar-measures"
    run bash "$NEW_ISSUES"
    assert_failure
    assert_line "SonarQube Cloud did not give the measures in their usual form."
  done
  for measures in \
    '[{"metric":"new_violations","value":"0"}]' \
    '[{"metric":"new_violations","period":{"index":1,"value":"0"}}]' \
    '[{"metric":"coverage"},{"metric":"new_violations","value":"0"}]' \
    '[{"metric":"new_violations","value":"0","periods":[]}]' \
    '[{"metric":"new_violations","periods":[{"index":1,"value":"0"}]}]'; do
    echo "{\"component\":{\"key\":\"the_project\",\"measures\":$measures,\"pullRequest\":\"7\"}}" > "$FAKE_DOCKER/sonar-measures"
    run bash "$NEW_ISSUES"
    assert_success
  done
  for form in '[{"total":1}]' '"1"' '{"pageSize":100}'; do
    echo "{\"total\":0,\"paging\":$form,\"issues\":[]}" > "$FAKE_DOCKER/sonar-issues"
    run bash "$NEW_ISSUES"
    assert_failure
    assert_line "SonarQube Cloud did not give the pages of the list in their usual form."
  done
  echo '{"total":null,"paging":{"total":0},"issues":[]}' > "$FAKE_DOCKER/sonar-issues"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_line "SonarQube Cloud did not give the pages of the list in their usual form."
  echo '{"total":0,"issues":[]}' > "$FAKE_DOCKER/sonar-issues"
  run bash "$NEW_ISSUES"
  assert_success
  echo '{"paging":{"total":0},"issues":[]}' > "$FAKE_DOCKER/sonar-issues"
  run bash "$NEW_ISSUES"
  assert_success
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
  assert_line "SonarQube Cloud did not give the list of the issues."
}

@test "an answer with text after the JSON fails the check" {
  echo 'an error' >> "$FAKE_DOCKER/sonar-issues"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_line "SonarQube Cloud did not give the list of the issues."
}

@test "a zero byte in the project, the pull request, the number or the list fails the check; without it the same answer passes" {
  local place text
  # The format of printf: the place of the zero byte is empty in the right answer.
  text='{"component":{"key":"the_%bproject","measures":[{"metric":"new_violations","periods":[{"value":"0%b"}]}],"pullRequest":"%b7"}}'
  # shellcheck disable=SC2059 # the text is the format
  answer() { printf "$text" "$@" > "$FAKE_DOCKER/sonar-measures"; }
  answer '' '' ''
  run bash "$NEW_ISSUES"
  assert_success
  for place in 1 2 3; do
    case "$place" in 1) answer '\0' '' '' ;; 2) answer '' '\0' '' ;; 3) answer '' '' '\0' ;; esac
    run bash "$NEW_ISSUES"
    assert_failure
  done
  answer '' '' ''
  printf '{"total":0,"paging":{"total":0},"issues":[\0]}' > "$FAKE_DOCKER/sonar-issues"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_line "SonarQube Cloud did not give the list of the issues."
}

@test "the service answers about another project or names none: the check fails" {
  local component
  for component in '"key":"other_project",' ''; do
    echo "{\"component\":{$component\"measures\":[{\"metric\":\"new_violations\",\"periods\":[{\"value\":\"0\"}]}],\"pullRequest\":\"7\"}}" > "$FAKE_DOCKER/sonar-measures"
    run bash "$NEW_ISSUES"
    assert_failure
    assert_output "SonarQube Cloud did not show the pull request 7; whether it has new issues is not known."
    assert_equal "$(step_output)" ""
  done
}

@test "two JSON objects in one answer fail the check" {
  echo '{}' >> "$FAKE_DOCKER/sonar-issues"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_line "SonarQube Cloud did not give the list of the issues."
}

@test "a list without the number of the issues fails the check" {
  echo '{"issues":[]}' > "$FAKE_DOCKER/sonar-issues"
  run bash "$NEW_ISSUES"
  assert_failure
  assert_line "SonarQube Cloud did not give the number of the issues in the list."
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
