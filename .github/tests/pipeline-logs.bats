#!/usr/bin/env bats
# The two scripts that carry the logs of a finished run to the storage, with a fake curl that plays GitHub and the storage,
# and the workflow that starts them.

setup() {
  load helpers
  prepare_step
  use_fake_curl
  mkdir "$FAKE_DOCKER/github"
  touch "$FAKE_DOCKER/storage"
  export GITHUB_REPOSITORY=samitova-ekaterina/ilp-backend GITHUB_KEY=key-of-github
  export RUN=77 ATTEMPT=2 WORKFLOW_NAME=Checks BRANCH='feature/a "b"' FOLDER="$BATS_TEST_TMPDIR/logs"
  # The commit of the finished run; GITHUB_SHA is the last commit of develop, as in a real run of the workflow.
  export COMMIT=5e0c1b79a2d4f6835e0c1b79a2d4f6835e0c1b79
  export LOGS_URL=https://logs-prod-1.grafana.net LOGS_USER=123 LOGS_KEY=key-of-the-storage
}

teardown() { check_fake_commands; }

# run_has <job>...: the list of the jobs of the run.
run_has() { (IFS=,; printf '{"total_count":%s,"jobs":[%s]}' "$#" "$*") > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs"; }

# job <number> <name> <conclusion> [<steps>]: one job of the list, with one step unless given.
job() { printf '{"id":%s,"run_id":77,"run_attempt":2,"head_sha":"%s","name":"%s","status":"completed","conclusion":"%s","steps":%s}' "$1" "$COMMIT" "$2" "$3" "${4:-[{\"number\":1\}]}"; }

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

# job_of <job>: the lines of that job of the workflow.
job_of() { sed -n "/^  $1:\$/,/^  [a-z-]*:\$/p" "$LOGS_WORKFLOW"; }

# refused <reason>: what the taking says of a list of the jobs that it does not believe.
refused() { printf '%s\n' "The list of the jobs is refused: $1." "GitHub did not give the whole list of the jobs of the run 77; no log is taken."; }

# stored <jq filter>: what the storage got, all requests together.
stored() { jq -s -r "$1" "$FAKE_DOCKER/storage"; }

@test "the logs of all jobs of the attempt are taken, without the skipped ones and those that never started" {
  run_has "$(job 1 Build success)" "$(job 2 'Code style' failure)" "$(job 3 Publish skipped)" "$(job 4 Deploy cancelled '[]')" "$(job 5 Tests failure '[]')" "$(job 6 Render skipped '[]')"
  log_of 1 one
  log_of 2 two
  run bash "$TAKE_LOGS"
  assert_success
  assert_output "$(printf '%s\n' 'The job Deploy ended before its first step (cancelled), so it has no log.' \
    'The job Tests ended before its first step (failure), so it has no log.' 'Logs taken: 2; not given by GitHub: 0.')"
  assert_equal "$(cat "$FOLDER/1.txt" "$FOLDER/2.txt")" onetwo
  assert_equal "$(curl_calls 'GET https://api.github.com/')" 3
  # Every question carries the key and stays on HTTPS, also after GitHub sends it on to the address of the log.
  assert_equal "$(grep -c -e '--proto =https --proto-redir =https .*--fail --location --max-time 120 --header Authorization: Bearer key-of-github --write-out %{http_code} ' "$FAKE_DOCKER/curl-arguments")" 3
}

@test "the jobs work for the repository that has called them: its logs are taken, and the stream carries its name" {
  # Not a name that the scripts know: a constant in its place would fit one of the two repositories.
  export GITHUB_REPOSITORY=samitova-ekaterina/ilp-frontend
  run_has "$(job 1 Build success)"
  log_of 1 '2026-12-23T00:00:01.0000000Z one\n'
  run bash "$TAKE_LOGS"
  assert_success
  assert_equal "$(curl_calls 'GET https://api.github.com/repos/samitova-ekaterina/ilp-frontend/actions/')" 2
  run bash "$SEND_LOGS"
  assert_success
  assert_output 'Lines sent to Grafana Cloud Logs: 1. To read them: {repository="ilp-frontend", run="77"}'
  assert_equal "$(stored '.[].streams[].stream.repository')" ilp-frontend
}

@test "a job of the list that cannot be read stops both steps, and no job is lost without a word" {
  local steps
  for steps in true '{}' '""' 0 null '[]'; do
    run_has "$(job 1 Build success)" "$(job 2 'Code style' success "$steps")" "$(job 3 Tests success)"
    run bash "$TAKE_LOGS"
    assert_failure
    assert_output "$(refused 'the job in place 2 has a wrong steps')"
    assert_equal "$(curl_calls /logs)" 0
  done
  taken 1 Build '2026-12-23T00:00:01.0000000Z one\n'
  jq -c '.jobs += [{id: 2, name: {}, conclusion: "success"}]' "$FOLDER/jobs.json" > "$FOLDER/new.json"
  mv "$FOLDER/new.json" "$FOLDER/jobs.json"
  run bash "$SEND_LOGS"
  assert_failure
  refute_output --partial "Lines sent"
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

@test "a log that hangs takes no time from the others, and the taking ends in eight minutes" {
  run_has "$(job 1 Build success)" "$(job 2 'Code style' success)" "$(job 3 Tests success)"
  echo 900 > "$FAKE_DOCKER/github/jobs_1_logs.takes"
  echo 900 > "$FAKE_DOCKER/github/jobs_2_logs.takes"
  log_of 3 three
  run bash "$TAKE_LOGS"
  assert_failure
  assert_line "GitHub did not give the log of the job Build."
  assert_line "GitHub did not give the log of the job Code style."
  assert_line "Logs taken: 1; not given by GitHub: 2."
  assert_equal "$(cat "$FOLDER/3.txt")" three
  assert [ ! -e "$FOLDER/1.txt" ]
  assert [ "$(cat "$FAKE_DOCKER/clock")" -le 1480 ]
}

@test "when the time is over in the middle of a round, the logs after it are not asked for" {
  run_has "$(job 1 A success)" "$(job 2 B success)" "$(job 3 C success)" "$(job 4 D success)" "$(job 5 E success)"
  for number in 1 2 3 4 5; do echo 900 > "$FAKE_DOCKER/github/jobs_${number}_logs.takes"; done
  run bash "$TAKE_LOGS"
  assert_failure
  assert_line "Logs taken: 0; not given by GitHub: 5."
  assert_equal "$(curl_calls '/actions/jobs/')" 4
  assert_equal "$(cat "$FAKE_DOCKER/clock")" 1480
}

@test "a list of the jobs that hangs is given up in eight minutes" {
  run_has "$(job 1 Build success)"
  echo 900 > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs.takes"
  run bash "$TAKE_LOGS"
  assert_failure
  assert_output "GitHub did not give the whole list of the jobs of the run 77; no log is taken."
  assert [ "$(cat "$FAKE_DOCKER/clock")" -le 1480 ]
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

@test "a list or a log with another code than 200 is not taken, also when curl calls it a success" {
  local code
  run_has "$(job 1 Build success)" "$(job 2 'Code style' success)"
  log_of 1 'a part of the log'
  log_of 2 two
  for code in 206 302; do
    echo "$code" > "$FAKE_DOCKER/github/jobs_1_logs.http"
    run bash "$TAKE_LOGS"
    assert_failure
    assert_line "GitHub did not give the log of the job Build."
    assert_line "Logs taken: 1; not given by GitHub: 1."
    assert [ ! -e "$FOLDER/1.txt" ]
  done
  echo 302 > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs.http"
  run bash "$TAKE_LOGS"
  assert_failure
  assert_output --partial "GitHub did not give the whole list of the jobs of the run 77; no log is taken."
}

@test "a list or a log whose transfer breaks off after the code 200 is not taken, and what comes whole at a later try is" {
  local ends jobs="$FAKE_DOCKER/github/runs_77_attempts_2_jobs" log="$FAKE_DOCKER/github/jobs_1_logs"
  run_has "$(job 1 Build success)" "$(job 2 'Code style' success)"
  log_of 1 '2026-12-23T00:00:01.0000000Z the beginning\n'
  log_of 2 '2026-12-23T00:00:02.0000000Z two\n'
  for ends in 18 28; do
    echo "$ends" > "$jobs.exit"
    : > "$FAKE_DOCKER/curl-calls"
    run bash "$TAKE_LOGS"
    assert_failure
    assert_output "GitHub did not give the whole list of the jobs of the run 77; no log is taken."
    assert_equal "$(curl_calls /logs)" 0
    run bash "$SEND_LOGS"
    assert_failure
    assert_output "There are no logs to send."
    rm "$jobs.exit"
    echo "$ends" > "$log.exit"
    : > "$FAKE_DOCKER/storage"
    run bash "$TAKE_LOGS"
    assert_failure
    assert_line "GitHub did not give the log of the job Build."
    assert_line "Logs taken: 1; not given by GitHub: 1."
    run bash "$SEND_LOGS"
    assert_success
    assert_equal "$(stored '.[].streams[].values[][1]')" two
    rm -r "$log.exit" "$FOLDER"
  done
  # Both come whole after the first pause.
  echo 18 | tee "$jobs.exit" > "$log.exit"
  # shellcheck disable=SC2016 # the line of the hook keeps its $ signs
  echo 'if [[ -f "$FAKE_DOCKER/github/runs_77_attempts_2_jobs.exit" ]]; then rm "$FAKE_DOCKER/github/runs_77_attempts_2_jobs.exit"; else rm -f "$FAKE_DOCKER/github/jobs_1_logs.exit"; fi' >> "$FAKE_DOCKER/sleep-hook"
  run bash "$TAKE_LOGS"
  assert_success
  assert_output "Logs taken: 2; not given by GitHub: 0."
}

@test "a list with a job that is not of this run, its attempt and its commit or contradicts itself is refused by its place, and no log of it is asked for or sent" {
  local right wrong name value said place
  right=$(job 1 Build success)
  log_of 1 '2026-12-23T00:00:01.0000000Z one\n'
  # The value that is changed, and the one that the refusal names when it is another.
  while read -r name value said; do
    for place in 1 2 3; do
      # The two right jobs and the wrong one, which stands first, in the middle or last.
      wrong=$(jq -c --arg name "$name" --argjson value "$value" '.id = 5 | .[$name] = $value' <<< "$right")
      jq -c -n --argjson right "$right" --argjson wrong "$wrong" --argjson place "$place" '
        [$right, ($right | .id = 2)] | .[:$place - 1] + [$wrong] + .[$place - 1:] | {total_count: length, jobs: .}' > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs"
      : > "$FAKE_DOCKER/curl-calls"
      run bash "$TAKE_LOGS"
      assert_failure
      assert_output "$(refused "the job in place $place has a wrong ${said:-$name}")"
      assert_equal "$(curl_calls /logs)" 0
      # The next step runs also after a failure of this one.
      run bash "$SEND_LOGS"
      assert_failure
      assert_output "There are no logs to send."
    done
  done << EOT
run_id 99
run_id "77"
run_id null
run_attempt 3
run_attempt 0
run_attempt 1.5
run_attempt "2"
head_sha "${COMMIT//0/f}"
head_sha "${COMMIT:0:7}fffffffffffffffffffffffffffffffff"
head_sha "$GITHUB_SHA"
id 1.5
id 0
id -1
id "5"
id null
name ""
name {}
status "in_progress" conclusion
status null
status ""
status "ended"
conclusion 7
conclusion ""
conclusion "success\n"
conclusion "Success"
conclusion "success\u0020"
conclusion "passed"
EOT
  # A job that a rerun did not repeat keeps the number of its first attempt.
  run_has "${right/'"run_attempt":2'/'"run_attempt":1'}"
  run bash "$TAKE_LOGS"
  assert_success
  # A job that GitHub does not show as ended yet has no outcome; its log is taken as that of an unknown one.
  for value in queued requested waiting pending in_progress; do
    run_has "$(jq -c --arg status "$value" '.status = $status | .conclusion = null' <<< "$right")"
    run bash "$TAKE_LOGS"
    assert_success
  done
  # Every outcome that GitHub names for a job is taken.
  for value in failure cancelled timed_out neutral action_required; do
    run_has "$(jq -c --arg outcome "$value" '.conclusion = $outcome' <<< "$right")"
    run bash "$TAKE_LOGS"
    assert_success
  done
}

@test "two jobs with one number are refused, because one log would get two names; two jobs with one name are taken" {
  run_has "$(job 1 Build success)" "$(job 2 Build success)"
  log_of 1 one
  log_of 2 two
  run bash "$TAKE_LOGS"
  assert_success
  assert_output "Logs taken: 2; not given by GitHub: 0."
  run_has "$(job 1 Build success)" "$(job 1 'Code style' success)"
  run bash "$TAKE_LOGS"
  assert_failure
  assert_output "$(refused 'the job in place 2 has a wrong id')"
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
  local one list reason
  one="{\"total_count\":1,\"jobs\":[$(job 1 Build success)]}"
  while IFS='|' read -r list reason; do
    echo "$list" > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs"
    run bash "$TAKE_LOGS"
    assert_failure
    assert_output "$(refused "$reason")"
  done << EOT
$one $one|it is not one list of jobs
[$one]|it is not one list of jobs
{"message":"Not Found"}|it is not one list of jobs
{"total_count":0,"jobs":{}}|it is not one list of jobs
{"total_count":101,"jobs":[]}|it does not hold as many jobs as it says
{"jobs":[]}|it does not hold as many jobs as it says
$one x|it cannot be read
a page|it cannot be read
{"total_count":1,"jobs":["Build"]}|the job in place 1 has a wrong form
{"total_count":1,"jobs":[null]}|the job in place 1 has a wrong form
EOT
  # A file with nothing in it was not given at all.
  : > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs"
  run bash "$TAKE_LOGS"
  assert_failure
  assert_output "GitHub did not give the whole list of the jobs of the run 77; no log is taken."
}

@test "a job that has not ended is not said to have ended: its log is asked for, and without it the step fails" {
  local status
  log_of 1 one
  for status in queued waiting in_progress; do
    run_has "$(job 1 Build success)" "$(job 2 Deploy success '[]' | jq -c --arg status "$status" '.status = $status | .conclusion = null')"
    echo 9 > "$FAKE_DOCKER/github/jobs_2_logs.fails"
    run bash "$TAKE_LOGS"
    assert_failure
    assert_line "GitHub did not give the log of the job Deploy."
    assert_line "Logs taken: 1; not given by GitHub: 1."
    refute_output --partial "ended before its first step"
  done
}

@test "the name of a job cannot begin a line of its own in the log" {
  run_has "$(job 1 Build success)" "$(job 2 'a\n::error::b' failure '[]')"
  log_of 1 one
  run bash "$TAKE_LOGS"
  assert_success
  assert_line "The job a ::error::b ended before its first step (failure), so it has no log."
}

@test "a run without a single log fails the step" {
  run_has "$(job 3 Publish skipped)"
  run bash "$TAKE_LOGS"
  assert_failure
  assert_output "Logs taken: 0; not given by GitHub: 0."
}

@test "without the number of the run or of the attempt or the commit GitHub is not asked" {
  RUN='77/../78' run bash "$TAKE_LOGS"
  assert_failure
  for wrong in ATTEMPT= ATTEMPT=0 COMMIT= COMMIT=0123456; do
    run env "$wrong" bash "$TAKE_LOGS"
    assert_failure
    assert_output "The number of the run or of its attempt or its commit is missing; no log is taken."
  done
  assert_equal "$(curl_calls .)" 0
}

@test "the lines of all jobs go in the order of the time, each with its job, in the stream of the run" {
  taken 1 Build '\xEF\xBB\xBF2026-12-23T00:00:01.0000000Z first\r\n2026-12-23T00:00:03.1234567Z third\r\n' \
    2 'Code style' '2026-12-23T00:00:02.0000000Z second\n'
  run bash "$SEND_LOGS"
  assert_success
  assert_output 'Lines sent to Grafana Cloud Logs: 3. To read them: {repository="ilp-backend", run="77"}'
  # The key goes to the storage and the limits of the time and of the repeats are there; the fake curl repeats nothing itself.
  run grep -c -e "--proto =https .*--max-time 60 --retry 4 --retry-delay 15 --retry-max-time 540 --retry-connrefused .*--user 123:key-of-the-storage --header Content-Type: application/json " "$FAKE_DOCKER/curl-arguments"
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

@test "lines at the end of a second go on into the next one and keep their order" {
  taken 1 Build "$(for i in {100..201}; do printf '2026-12-23T00:00:01.9999999Z %s\\n' "$i"; done)2026-12-23T00:00:02.0000000Z 202\\n2026-12-23T00:00:02.5000000Z 203\\n"
  run bash "$SEND_LOGS"
  assert_success
  assert_equal "$(stored '[.[].streams[].values[] | {time: .[0], text: .[1]}] | (sort_by(.time) == .) and (([.[].time] | unique | length) == length) and ([.[].text | tonumber] == [range(100; 204)])')" true
  assert_equal "$(stored '.[].streams[].values[-1][0]')" 1797984002500000000
}

@test "the first lines of a log without a time take the first time of the log" {
  taken 1 Build 'no time yet\n2026-12-23T00:00:01.0000000Z one\n'
  run bash "$SEND_LOGS"
  assert_success
  assert_equal "$(stored '.[].streams[].values[] | "\(.[0]) \(.[1])"')" "$(printf '%s\n' '1797984001000000000 no time yet' '1797984001000000001 one')"
}

@test "a log without any time is named, the others are sent, and the step fails" {
  taken 1 Build '2026-12-23T00:00:01.0000000Z one\n' 2 'Code style' 'a page of GitHub\n'
  run bash "$SEND_LOGS"
  assert_failure
  assert_line "The log of the job Code style has no time in it and cannot be sent."
  assert_line --partial "Lines sent to Grafana Cloud Logs: 1."
  assert_equal "$(stored '.[].streams[].values[][1]')" one
}

@test "a log with a time that cannot be read is named, the others are sent, and the step fails" {
  taken 1 Build '2026-12-23T00:00:01.0000000Z one\n' 3 Tests '2026-99-99T00:00:01.0000000Z three\n'
  run bash "$SEND_LOGS"
  assert_failure
  assert_line "The log of the job Tests could not be read and is not sent."
  assert_line --partial "Lines sent to Grafana Cloud Logs: 1."
  assert_equal "$(stored '.[].streams[].values[][1]')" one
}

@test "a log without any text is named, the others are sent, and the step fails" {
  # Only the time and a space, only the time, only colours.
  for empty in '2026-12-23T00:00:02.0000000Z \n' '2026-12-23T00:00:02.0000000Z\n' '2026-12-23T00:00:02.0000000Z \033[36;1m\033[0m\n'; do
    : > "$FAKE_DOCKER/storage"
    taken 1 Build '2026-12-23T00:00:01.0000000Z one\n' 2 'Code style' "$empty" 3 Tests '2026-12-23T00:00:03.0000000Z three\n'
    run bash "$SEND_LOGS"
    assert_failure
    assert_line "The log of the job Code style has no text in it, there is nothing to send."
    assert_line --partial "Lines sent to Grafana Cloud Logs: 2."
    assert_equal "$(stored '[.[].streams[].values[][1]] | join(" ")')" "one three"
  done
}

@test "a log of one line keeps its time behind the mark of the file and before the end of a line of Windows" {
  taken 1 Build '\xEF\xBB\xBF2026-12-23T00:00:01.0000000Z one\r\n' 2 'Code style' '2026-12-23T00:00:02.0000000Z\r\ntwo\r\n'
  run bash "$SEND_LOGS"
  assert_success
  assert_equal "$(stored '.[].streams[].values[] | "\(.[0]) \(.[1])"')" "$(printf '%s\n' '1797984001000000000 one' '1797984002000000000 two')"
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
  assert_line --regexp '^The storage did not confirm that it took the logs; lines confirmed before that: (3[0-9]) of 50, the next ones may have come\. Its last code: 400\. Its answer: entry too far behind$'
  refute_output --partial key-of-the-storage
}

@test "only the code 204 counts as sent: an answer without an error is not enough" {
  taken 1 Build "$(for i in {10..59}; do printf '2026-12-23T00:00:%s.0000000Z %060000d\\n' "$i" 0; done)"
  echo 2 > "$FAKE_DOCKER/storage.fails-from"
  for code in 260 302 200; do
    : > "$FAKE_DOCKER/curl-calls"
    echo "$code" > "$FAKE_DOCKER/storage.code"
    run bash "$SEND_LOGS"
    assert_failure
    assert_line --regexp "^The storage did not confirm that it took the logs; lines confirmed before that: (3[0-9]) of 50, the next ones may have come\\. Its last code: $code\\. "
    refute_output --partial "Lines sent to Grafana Cloud Logs"
  done
}

@test "a try of the sending gets no more than the time that is left" {
  taken 1 Build "$(for i in {10..59}; do printf '2026-12-23T00:00:%s.0000000Z %060000d\\n' "$i" 0; done)"
  echo 500 > "$FAKE_DOCKER/storage.takes"
  run bash "$SEND_LOGS"
  assert_success
  assert_equal "$(grep -c -e '--max-time 39 .*--retry-max-time 39 ' "$FAKE_DOCKER/curl-arguments")" 1
}

@test "a slow storage is given up in nine minutes" {
  taken 1 Build "$(for i in {10..59}; do printf '2026-12-23T00:00:%s.0000000Z %060000d\\n' "$i" 0; done)"
  echo 541 > "$FAKE_DOCKER/storage.takes"
  run bash "$SEND_LOGS"
  assert_failure
  assert_line --regexp '^The time is over; lines that the storage has taken: (3[0-9]) of 50, the others are not sent\.$'
  assert_equal "$(curl_calls 'POST https://logs-prod-1.grafana.net/')" 1
}

@test "the time limit of the job holds the taking, the sending with a last try, and five minutes more" {
  local limit take send try
  limit=$(job_of send | sed -n 's/^    timeout-minutes: \([0-9][0-9]*\)$/\1/p')
  take=$(sed -n 's/^take_seconds=\([0-9][0-9]*\)$/\1/p' "$TAKE_LOGS")
  send=$(sed -n 's/^send_seconds=\([0-9][0-9]*\)$/\1/p' "$SEND_LOGS")
  try=$(sed -n 's/^try_seconds=\([0-9][0-9]*\)$/\1/p' "$SEND_LOGS")
  assert_regex "$limit $take $send $try" '^[0-9]+ [0-9]+ [0-9]+ [0-9]+$'
  assert [ $((limit * 60)) -ge $((take + send + try + 300)) ]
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

@test "a clock that fails before a question costs only this try" {
  run_has "$(job 1 Build success)"
  log_of 1 one
  # The first call gives the end of the time, the second one stands in the first question.
  run_failing date 2 '*' "$TAKE_LOGS"
  assert_success
  assert_output "Logs taken: 1; not given by GitHub: 0."
}

@test "a clock that fails before the pause does not end the tries: the next question reads the time again" {
  run_has "$(job 1 Build success)"
  log_of 1 one
  echo 1 > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs.fails"
  # The first call gives the end of the time, the second one stands in the first question, the third one before the pause.
  run_failing date 3 '*' "$TAKE_LOGS"
  assert_success
  assert_equal "${output##*$'\n'}" "Logs taken: 1; not given by GitHub: 0."
  assert_equal "$(cat "$FAKE_DOCKER/sleeps")" 10
}

@test "a command that fails without a word while the logs are taken is named" {
  local command number
  run_has "$(job 1 Build success)"
  log_of 1 one
  while read -r command number; do
    run_failing "$command" "$number" '*' "$TAKE_LOGS"
    assert_named take-logs.sh
  done << 'CALLS'
mkdir 1
date 1
jq 2
jq 3
CALLS
}

@test "a command that fails without a word before a part of the logs is not taken for logs that were sent, and the lines that were are told" {
  local command number parts sent
  taken 1 Build "$(for i in {10..59}; do printf '2026-12-23T00:00:%s.0000000Z %060000d\\n' "$i" 0; done)"
  # wc counts all the lines and then those of each of the two parts; date gives the end of the time and stands before each part.
  while read -r command number parts sent; do
    : > "$FAKE_DOCKER/curl-calls"
    run_failing "$command" "$number" '*' "$SEND_LOGS"
    assert_named send-logs.sh "[.] Lines that the storage has taken: ${sent}[.]"
    refute_output --partial "Lines sent to Grafana Cloud Logs"
    assert_equal "$command $number: $(curl_calls 'POST https://logs-prod-1.grafana.net/')" "$command $number: $parts"
  done << 'CALLS'
sort 1 0 0
split 1 0 0
wc 1 0 0
date 1 0 0
wc 2 0 0
date 2 0 0
sleep 1 1 3[0-9]
wc 3 1 3[0-9]
date 3 1 3[0-9]
CALLS
}

@test "nothing taken or only empty logs: the step fails and sends nothing" {
  run bash "$SEND_LOGS"
  assert_failure
  assert_output "There are no logs to send."
  taken 1 Build '2026-12-23T00:00:01.0000000Z \n'
  run bash "$SEND_LOGS"
  assert_failure
  assert_line "The log of the job Build has no text in it, there is nothing to send."
  assert_line "The logs of the run 77 have no lines; nothing is sent."
  assert_equal "$(curl_calls .)" 0
}

@test "the log of a job that was not taken does not stop the others" {
  taken 1 Build '2026-12-23T00:00:01.0000000Z one\n' 2 'Code style' '2026-12-23T00:00:02.0000000Z two\n'
  rm "$FOLDER/1.txt"
  run bash "$SEND_LOGS"
  assert_success
  assert_equal "$(stored '.[].streams[].values[][1]')" two
}

@test "the key of the logs and the address of Teams stand next to the scripts of the same commit as their workflow only" {
  # The outline is written again after an intended change, so these settings are checked by themselves too.
  local job
  for job in send write; do
    run job_of "$job"
    # The whole step up to the next one: the scripts are those of this repository also when ilp-frontend calls the job, and of the commit
    # of this very file: a job that is started again keeps its file, and newer scripts could ask it for a value that it does not give.
    assert_equal "$(sed -n '/^        uses: /,/^      - /p' <<< "$output" | sed '$d; /^ *#/d; s/checkout@.*/checkout/')" "        uses: actions/checkout
        with:
          repository: samitova-ekaterina/ilp-backend
          ref: \${{ job.workflow_sha }}
          persist-credentials: false"
    assert_equal "$(grep -c 'uses: ' <<< "$output")" 1
  done
}

@test "a step that fails leaves the job green in ilp-frontend only, so that Render still deploys the site" {
  local job
  for job in send write; do
    run job_of "$job"
    # Every step has the line: one step without it is enough to turn the job red.
    assert_equal "$(grep -c '^      - ' <<< "$output")" "$(grep -c -x -F "        continue-on-error: \${{ github.repository != 'samitova-ekaterina/ilp-backend' }}" <<< "$output")"
  done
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
