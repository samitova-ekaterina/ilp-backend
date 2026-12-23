#!/usr/bin/env bats
# The two scripts that carry the logs of a finished run to the storage, with a fake curl that plays GitHub and the storage,
# and the workflow that starts them.

setup() {
  load helpers
  prepare_step
  use_fake_curl
  # The scripts work with the time inside the logs, not with the clock.
  rm "$FAKE_DOCKER/bin/date"
  mkdir "$FAKE_DOCKER/github"
  touch "$FAKE_DOCKER/storage"
  export GITHUB_REPOSITORY=samitova-ekaterina/ilp-backend GITHUB_KEY=key-of-github
  export RUN=77 ATTEMPT=2 WORKFLOW_NAME=Checks BRANCH='feature/a "b"' FOLDER="$BATS_TEST_TMPDIR/logs"
  export LOGS_URL=https://logs-prod-1.grafana.net LOGS_USER=123 LOGS_KEY=key-of-the-storage
}

teardown() { check_fake_commands; }

# run_has <job>...: the list of the jobs of the run.
run_has() { (IFS=,; printf '{"total_count":%s,"jobs":[%s]}' "$#" "$*") > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs"; }

# job <number> <name> <conclusion> [<steps>]: one job of the list, with one step unless given.
job() { printf '{"id":%s,"name":"%s","conclusion":"%s","steps":%s}' "$1" "$2" "$3" "${4:-[{\"number\":1\}]}"; }

# log_of <job> <text>: the log that GitHub keeps of the job.
log_of() { printf '%b' "$2" > "$FAKE_DOCKER/github/jobs_$1_logs"; }

# taken <job number> <name> <text>...: a log that has been taken already, for the tests of the sending. RESULT: how the jobs ended.
taken() {
  mkdir -p "$FOLDER"
  local jobs='[]'
  while [[ $# -gt 0 ]]; do
    jobs=$(jq -c --argjson job "$(job "$1" "$2" "${RESULT:-success}")" '. + [$job]' <<< "$jobs")
    printf '%b' "$3" > "$FOLDER/$1.txt"
    shift 3
  done
  jq -c '{jobs: .}' <<< "$jobs" > "$FOLDER/jobs.json"
}

# stored <jq filter>: what the storage got, all requests together.
stored() { jq -s -r "$1" "$FAKE_DOCKER/storage"; }

@test "the logs of all jobs of the attempt are taken, without the skipped ones and those that never started" {
  run_has "$(job 1 Build success)" "$(job 2 'Code style' failure)" "$(job 3 Publish skipped)" "$(job 4 Deploy cancelled '[]')"
  log_of 1 one
  log_of 2 two
  run bash "$TAKE_LOGS"
  assert_success
  assert_output "Logs taken: 2; not given by GitHub: 0."
  assert_equal "$(cat "$FOLDER/1.txt" "$FOLDER/2.txt")" onetwo
  assert_equal "$(curl_calls 'GET https://api.github.com/')" 3
  # Every question carries the key and stays on HTTPS, also after GitHub sends it on to the address of the log.
  assert_equal "$(grep -c -e '--proto =https --proto-redir =https .*--fail --location --max-time 120 --header Authorization: Bearer key-of-github ' "$FAKE_DOCKER/curl-arguments")" 3
}

@test "a log that is late is asked for again" {
  run_has "$(job 1 Build success)"
  log_of 1 one
  echo 5 > "$FAKE_DOCKER/github/jobs_1_logs.fails"
  run bash "$TAKE_LOGS"
  assert_success
  assert_equal "$(cat "$FOLDER/1.txt")" one
  assert_equal "$(tr '\n' ' ' < "$FAKE_DOCKER/sleeps")" "10 10 10 10 10 "
}

@test "a log that GitHub does not give is named, the others are taken, and the step fails" {
  run_has "$(job 1 Build success)" "$(job 2 'Code style' success)"
  log_of 2 two
  echo 6 > "$FAKE_DOCKER/github/jobs_1_logs.fails"
  run bash "$TAKE_LOGS"
  assert_failure
  assert_line "GitHub did not give the log of the job Build."
  assert_line "Logs taken: 1; not given by GitHub: 1."
  assert [ ! -e "$FOLDER/1.txt" ]
  assert_equal "$(cat "$FOLDER/2.txt")" two
}

@test "an empty log is not taken for a log" {
  run_has "$(job 1 Build success)"
  log_of 1 ''
  run bash "$TAKE_LOGS"
  assert_failure
  assert_line "GitHub did not give the log of the job Build."
  assert [ ! -e "$FOLDER/1.txt" ]
}

@test "a list of the jobs that is cut, broken or not given stops the step" {
  for list in '{"total_count":101,"jobs":[]}' '{"message":"Not Found"}' 'a page' ''; do
    echo "$list" > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs"
    run bash "$TAKE_LOGS"
    assert_failure
    assert_line "GitHub did not give the whole list of the jobs of the run 77; no log is taken."
  done
}

@test "a run without a single log fails the step" {
  run_has "$(job 3 Publish skipped)"
  run bash "$TAKE_LOGS"
  assert_failure
  assert_output "Logs taken: 0; not given by GitHub: 0."
}

@test "without the number of the run or of the attempt GitHub is not asked" {
  RUN='77/../78' run bash "$TAKE_LOGS"
  assert_failure
  ATTEMPT='' run bash "$TAKE_LOGS"
  assert_failure
  assert_output "The number of the run or of its attempt is missing; no log is taken."
  assert_equal "$(curl_calls .)" 0
}

@test "the lines of all jobs go in the order of the time, each with its job, in the stream of the run" {
  taken 1 Build '\xEF\xBB\xBF2026-12-23T00:00:01.0000000Z first\r\n2026-12-23T00:00:03.1234567Z third\r\n' \
    2 'Code style' '2026-12-23T00:00:02.0000000Z second\n'
  run bash "$SEND_LOGS"
  assert_success
  assert_output 'Lines sent to Grafana Cloud Logs: 3. To read them: {repository="ilp-backend", run="77"}'
  # The key goes to the storage and the limits of the time and of the repeats are there; the fake curl repeats nothing itself.
  run grep -c -e "--proto =https .*--max-time 60 --retry 4 --retry-delay 15 --retry-connrefused --user 123:key-of-the-storage --header Content-Type: application/json " "$FAKE_DOCKER/curl-arguments"
  assert_output 1
  assert_equal "$(stored '.[].streams[].stream | tojson')" '{"service_name":"pipeline","repository":"ilp-backend","workflow":"Checks","run":"77","attempt":"2"}'
  assert_equal "$(stored '.[].streams[].values[] | "\(.[0]) \(.[1]) \(.[2].job_name)"')" "$(printf '%s\n' \
    '1797984001000000000 first Build' '1797984002000000000 second Code style' '1797984003123456700 third Build')"
  assert_equal "$(stored '.[0].streams[0].values[0][2] | "\(.conclusion) \(.branch)"')" 'success feature/a "b"'
}

@test "every line says how its job ended, also when GitHub has not said it" {
  RESULT=failure taken 1 Build '2026-12-23T00:00:01.0000000Z one\n'
  jq -c '.jobs += [{id: 2, name: "Code style", conclusion: null}]' "$FOLDER/jobs.json" > "$FOLDER/new" && mv "$FOLDER/new" "$FOLDER/jobs.json"
  echo '2026-12-23T00:00:02.0000000Z two' > "$FOLDER/2.txt"
  run bash "$SEND_LOGS"
  assert_success
  assert_equal "$(stored '[.[].streams[].values[][2].conclusion] | join(" ")')" "failure unknown"
}

@test "a hundred and more lines of one moment keep their order, and the next moment comes after them" {
  taken 1 Build "$(for i in {100..349}; do printf '2026-12-23T00:00:01.0000000Z %s\\n' "$i"; done)2026-12-23T00:00:01.0000001Z 350\\n2026-12-23T00:00:01.9999999Z 351\\n"
  run bash "$SEND_LOGS"
  assert_success
  assert_equal "$(stored '[.[].streams[].values[] | {time: .[0], text: .[1]}] | (sort_by(.time) == .) and (([.[].time] | unique | length) == length) and ([.[].text | tonumber] == [range(100; 352)])')" true
}

@test "colours and empty lines are left out, and a line without the time keeps the time before it" {
  taken 1 Build '2026-12-23T00:00:01.0000000Z \033[36;1mblue\033[0m text\n2026-12-23T00:00:01.5000000Z \n2026-12-23T00:00:02.0000000Z\nits second line\n'
  run bash "$SEND_LOGS"
  assert_success
  assert_equal "$(stored '.[].streams[].values[] | "\(.[0]) \(.[1])"')" "$(printf '%s\n' '1797984001000000000 blue text' '1797984002000000000 its second line')"
}

@test "lines of one moment keep their order, and the same text twice stays twice" {
  taken 1 Build '2026-12-23T00:00:01.0000000Z b\n2026-12-23T00:00:01.0000000Z a\n2026-12-23T00:00:01.0000000Z a\n2026-12-23T00:00:02.0000000Z c\n'
  run bash "$SEND_LOGS"
  assert_success
  assert_equal "$(stored '.[].streams[].values[] | "\(.[0]) \(.[1])"')" "$(printf '%s\n' \
    '1797984001000000000 b' '1797984001000000001 a' '1797984001000000002 a' '1797984002000000000 c')"
}

@test "a line that is too long for the storage is cut, and the cut is named" {
  taken 1 Build "2026-12-23T00:00:01.0000000Z $(printf 'x%.0s' {1..60001})\n2026-12-23T00:00:02.0000000Z $(printf 'y%.0s' {1..60000})\n"
  run bash "$SEND_LOGS"
  assert_success
  assert_equal "$(stored '.[].streams[].values[0][1][59999:]')" "x [the rest of the line is cut]"
  assert_equal "$(stored '.[].streams[].values[1][1] | length')" 60000
}

@test "a long log goes in parts, a second apart, and no line is lost" {
  taken 1 Build "$(for i in {10..59}; do printf '2026-12-23T00:00:%s.0000000Z %s%060000d\\n' "$i" "$i" 0; done)"
  run bash "$SEND_LOGS"
  assert_success
  assert_equal "$(curl_calls 'POST https://logs-prod-1.grafana.net/')" 2
  assert_equal "$(cat "$FAKE_DOCKER/sleeps")" 1
  assert_equal "$(stored '[.[].streams[].values[][1][0:2]] | join(" ")')" "$(echo {10..59})"
}

@test "a refusal of the storage fails the step, says what was sent and does not show the key" {
  taken 1 Build "$(for i in {10..59}; do printf '2026-12-23T00:00:%s.0000000Z %060000d\\n' "$i" 0; done)"
  echo 2 > "$FAKE_DOCKER/storage.fails-from"
  run bash "$SEND_LOGS"
  assert_failure
  assert_line --regexp '^The storage did not take the logs; lines sent before that: (3[0-9]) of 50\. Its answer: entry too far behind$'
  refute_output --partial key-of-the-storage
}

@test "without the address, the user or the key nothing is sent, and the message names the settings" {
  taken 1 Build '2026-12-23T00:00:01.0000000Z text\n'
  for wrong in 'LOGS_URL=' 'LOGS_URL=https://example.com' 'LOGS_URL=https://logs-prod-1.grafana.net/loki' 'LOGS_URL=http://logs-prod-1.grafana.net' 'LOGS_URL=https://evilgrafana.net' 'LOGS_USER=' 'LOGS_USER=1:2' 'LOGS_KEY='; do
    run env "$wrong" bash "$SEND_LOGS"
    assert_failure
    assert_output "The variables GRAFANA_LOGS_URL and GRAFANA_LOGS_USER or the secret GRAFANA_LOGS_KEY are missing or have another form; the logs are not sent."
  done
  assert_equal "$(curl_calls .)" 0
}

@test "nothing taken or only empty logs: the step fails and sends nothing" {
  run bash "$SEND_LOGS"
  assert_failure
  assert_output "There are no logs to send."
  taken 1 Build '2026-12-23T00:00:01.0000000Z \n'
  run bash "$SEND_LOGS"
  assert_failure
  assert_output "The logs of the run 77 have no lines; nothing is sent."
  assert_equal "$(curl_calls .)" 0
}

@test "the log of a job that was not taken does not stop the others" {
  taken 1 Build '2026-12-23T00:00:01.0000000Z one\n' 2 'Code style' '2026-12-23T00:00:02.0000000Z two\n'
  rm "$FOLDER/1.txt"
  run bash "$SEND_LOGS"
  assert_success
  assert_equal "$(stored '.[].streams[].values[][1]')" two
}

@test "the key of the logs stands next to the scripts of develop only" {
  # The outline leaves out the settings of the actions, so this one is checked by itself.
  run sed -n '/uses: actions\/checkout/,/^      - name: /p' "$LOGS_WORKFLOW"
  assert_line '          persist-credentials: false'
  refute_line --regexp '^ +(ref|repository|path): '
  assert_equal "$(grep -c 'uses: ' "$LOGS_WORKFLOW")" 1
}

@test "the workflow that sends the logs has the triggers, the rights, the conditions, the values and the commands of its outline" {
  bash "$BATS_TEST_DIRNAME/workflow-outline.sh" "$LOGS_WORKFLOW" > "$BATS_TEST_TMPDIR/outline.txt"
  run diff -u "$BATS_TEST_DIRNAME/send-logs-outline.txt" "$BATS_TEST_TMPDIR/outline.txt"
  if [[ "$status" -ne 0 ]]; then
    fail "send-logs.yml differs from its outline. After an intended change write the outline again, in bash:
bash .github/tests/workflow-outline.sh .github/workflows/send-logs.yml > .github/tests/send-logs-outline.txt
$output"
  fi
}
