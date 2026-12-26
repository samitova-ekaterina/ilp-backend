#!/usr/bin/env bats
# The step that starts the set of docker-compose.yml and asks one request, with a fake docker, a fake curl and a fake clock.

setup() {
  load helpers
  prepare_step
  use_fake_docker
  use_fake_curl
  unset COMPOSE_PROJECT_NAME ILP_SERVER_PORT ILP_LIQUIBASE_CONTEXTS
  export GITHUB_ACTIONS=true ILP_SERVER_IMAGE=ilp-backend:local-check SERVICE=http://127.0.0.1:8080
  export ILP_DB_ADMIN_PASSWORD=old LIQUIBASE_COMMAND_PASSWORD=old ILP_APP_PASSWORD=old
  service_says health 1 '{"status":"UP"}'
  service_says languages 1 "$TWO"
}

teardown() { check_fake_commands; }

TWO='[{"code":"en","name":"English"},{"code":"ru","name":"Russian"}]'
UP='compose --file docker-compose.yml up --detach --pull never database server'
WRITTEN='compose --file docker-compose.yml exec -T server sh -c if test -f logs/server.log && test -s logs/server.log; then echo written; else echo missing; fi'
DOWN='compose --file docker-compose.yml down --volumes'
LOGS='compose --file docker-compose.yml ps --all
compose --file docker-compose.yml logs --no-color'

# passwords: the three passwords that the set got at its last start, <name>=<value>.
passwords() { grep -E '^(ILP_DB_ADMIN_PASSWORD|LIQUIBASE_COMMAND_PASSWORD|ILP_APP_PASSWORD)=' "$FAKE_DOCKER/compose-up.env"; }

# name_at <up or down>: the name of the set at that call.
name_at() { sed -n 's/^COMPOSE_PROJECT_NAME=//p' "$FAKE_DOCKER/compose-$1.env"; }

all_calls() { cat "$FAKE_DOCKER/calls"; }

@test "the set starts, answers and is removed" {
  service_says health 1 down
  service_says health 2 '{"status":"DOWN"}' 503
  service_says health 3 '{"status":"UP"}'
  run bash "$LOCAL_ENVIRONMENT"
  assert_success
  assert_line "The image of the server: ilp-backend:local-check."
  assert_line "The server is healthy after 6 s."
  assert_line "/api/v1/languages names 2 languages."
  assert_equal "$(all_calls)" "$UP"$'\n'"$WRITTEN"$'\n'"$DOWN"
  assert_equal "$(step_output)" $'waited=6\nlanguages=2\nremoved=true'
}

@test "every run has three new passwords of its own, each hidden in the log" {
  local first name password
  export ILP_EXTRA_PASSWORD=other COMPOSE_LABEL=PASSWORD
  run bash "$LOCAL_ENVIRONMENT"
  assert_success
  first=$(passwords)
  for name in ILP_DB_ADMIN_PASSWORD LIQUIBASE_COMMAND_PASSWORD ILP_APP_PASSWORD; do
    password=$(sed -n "s/^$name=//p" <<< "$first")
    assert_regex "$password" '^[0-9a-f]{48}$'
    assert_line "::add-mask::$password"
    # Nowhere else in the log.
    assert_equal "$(grep -c -F "$password" <<< "$output")" 1
  done
  assert_equal "$(sed 's/^[^=]*=//' <<< "$first" | sort -u | wc -l)" 3
  run bash "$LOCAL_ENVIRONMENT"
  assert_equal "$( (passwords; echo "$first") | sed 's/^[^=]*=//' | sort -u | wc -l)" 6
}

@test "outside GitHub no password is printed, also when the set is not removed" {
  local password
  unset GITHUB_ACTIONS GITHUB_OUTPUT
  echo 1 > "$FAKE_DOCKER/compose-down.code"
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_equal "$(passwords | wc -l)" 3
  while IFS= read -r password; do refute_output --partial "$password"; done < <(passwords | sed 's/^[^=]*=//')
  refute_output --partial "add-mask"
}

@test "every run erases only the set that it has started, whatever name is set, also after a failed start; the image is the one of the job" {
  local first
  export COMPOSE_PROJECT_NAME=ilp
  run bash "$LOCAL_ENVIRONMENT"
  assert_success
  first=$(name_at up)
  assert_regex "$first" '^ilp-check-[0-9a-f]{12}$'
  assert_equal "$(name_at down)" "$first"
  assert_equal "$(grep -c -x 'ILP_SERVER_IMAGE=ilp-backend:local-check' "$FAKE_DOCKER/compose-up.env")" 1
  echo 1 > "$FAKE_DOCKER/compose-up.code"
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_equal "$(name_at down)" "$(name_at up)"
  assert_not_equal "$(name_at up)" "$first"
}

@test "Compose gets the name of the set also when the computer has none" {
  unset COMPOSE_PROJECT_NAME
  run bash "$LOCAL_ENVIRONMENT"
  assert_success
  assert_regex "$(name_at up)" '^ilp-check-[0-9a-f]{12}$'
  assert_equal "$(name_at down)" "$(name_at up)"
}

@test "without an image of the caller the log says that the one of the Compose file is tried" {
  unset ILP_SERVER_IMAGE
  run bash "$LOCAL_ENVIRONMENT"
  assert_success
  assert_line "The image of the server: the one that docker-compose.yml names."
}

@test "neither another Compose file nor other settings or services are used, also after a failed start" {
  local code
  export COMPOSE_FILE=other.yml COMPOSE_ENV_FILES=other.env COMPOSE_DISABLE_ENV_FILE=false COMPOSE_PROFILES=log-search
  for code in 0 1; do
    echo "$code" > "$FAKE_DOCKER/compose-up.code"
    : > "$FAKE_DOCKER/calls"
    run bash "$LOCAL_ENVIRONMENT"
    assert_equal "$status" "$code"
    # Every call names the file itself, and that is stronger than the variable.
    assert_equal "$(grep -c -v '^compose --file docker-compose.yml ' "$FAKE_DOCKER/calls")" 0
    assert_equal "$(sed -n '/^COMPOSE_\(DISABLE\|ENV\|PROFILES\)/p' "$FAKE_DOCKER/compose-up.env" "$FAKE_DOCKER/compose-down.env")" $'COMPOSE_DISABLE_ENV_FILE=true\nCOMPOSE_DISABLE_ENV_FILE=true'
  done
}

@test "another port is asked when it is set" {
  export ILP_SERVER_PORT=18080 SERVICE=http://127.0.0.1:18080
  run bash "$LOCAL_ENVIRONMENT"
  assert_success
  assert_equal "$(grep -c -x 'ILP_SERVER_PORT=18080' "$FAKE_DOCKER/compose-up.env")" 1
}

@test "a set that does not start fails the step with the logs, is asked nothing and is removed" {
  echo 1 > "$FAKE_DOCKER/compose-up.code"
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_line "The database and the server did not start."
  assert_line "The logs of the services (fake)"
  assert_equal "$(all_calls)" "$UP"$'\n'"$LOGS"$'\n'"$DOWN"
  assert_equal "$(curl_calls .)" 0
  assert_equal "$(step_output)" $'why=The database and the server did not start.\nremoved=true'
}

@test "a server that does not become healthy within three minutes fails the step with its answer and the logs" {
  service_says health 1 '{"status":"DOWN"}' 503
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_line "The last answer of the server:"
  assert_line 'The answer of /actuator/health has the HTTP code 503: {"status":"DOWN"}'
  assert_line "The server did not become healthy within 180 seconds."
  assert_line "The logs of the services (fake)"
  assert_equal "$(pauses)" 60
  assert_equal "$(curl_calls /api/v1/languages)" 0
  assert_equal "$(step_output)" $'why=The server did not become healthy within 180 seconds.\nremoved=true'
}

@test "only one whole JSON object with the status UP and the HTTP code 200 is a healthy server" {
  service_says health 1 '{"status":"UP"}' 503
  service_says health 2 '{"status":"UP"}' 200 18
  service_says health 3 '{"status":"UP"}{"status":"UP"}'
  service_says health 4 ''
  service_says health 5 '"UP"'
  service_says health 6 '<html>UP</html>'
  service_says health 7 '{"status":"UNKNOWN"}'
  service_says health 8 '{"status":"UP"}'
  run bash "$LOCAL_ENVIRONMENT"
  assert_success
  assert_equal "$(pauses)" 7
}

@test "a server that takes a question and does not answer is not waited for longer than the limit of one question" {
  service_takes health 11
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_line "No whole answer from /actuator/health."
  # With the pauses 14 questions fit into 180 seconds; one more reads the answer for the log.
  assert_equal "$(curl_calls /actuator/health)" 15
  # The 14th question starts after 13 of 10 seconds with their pauses of 3, at 169; the 15th would start after the end.
  assert_equal "$(tail -n 1 "$FAKE_DOCKER/sleeps")" 1
}

@test "an answer counts up to the end of the three minutes and not after it" {
  local seconds
  for seconds in 179 180; do
    question_starts_late health 1 "$seconds"
    run bash "$LOCAL_ENVIRONMENT"
    assert_success
    assert_line "The server is healthy after $seconds s."
  done
  for seconds in 181 192; do
    : > "$FAKE_DOCKER/calls"
    : > "$FAKE_DOCKER/curl-calls"
    : > "$GITHUB_OUTPUT"
    question_starts_late health 1 "$seconds"
    run bash "$LOCAL_ENVIRONMENT"
    assert_failure
    assert_line "The server was healthy only after $seconds s, later than 180 seconds: the answer does not count."
    assert_equal "$(curl_calls /api/v1/languages)" 0
    assert_equal "$(all_calls)" "$UP"$'\n'"$LOGS"$'\n'"$DOWN"
    assert_equal "$(step_output)" "why=The server was healthy only after $seconds s, later than 180 seconds: the answer does not count."$'\nremoved=true'
  done
}

@test "the last pause and the last question end with the three minutes" {
  service_says health 1 '{"status":"DOWN"}' 503
  question_starts_late health 1 178
  service_says health 2 '{"status":"UP"}'
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_line "The server did not become healthy within 180 seconds."
  assert_equal "$(cat "$FAKE_DOCKER/sleeps")" 2
  : > "$FAKE_DOCKER/curl-arguments"
  : > "$FAKE_DOCKER/curl-calls"
  question_starts_late health 1 173
  run bash "$LOCAL_ENVIRONMENT"
  assert_success
  assert_line "The server is healthy after 176 s."
  assert_equal "$(grep -o -e '--max-time [0-9]*' "$FAKE_DOCKER/curl-arguments")" $'--max-time 10\n--max-time 4\n--max-time 10'
}

@test "an answer with a zero byte in it is not a right one" {
  printf '{"status":"U\0P"}' > "$FAKE_DOCKER/health/1"
  service_says health 2 '{"status":"UP"}'
  run bash "$LOCAL_ENVIRONMENT"
  assert_success
  assert_line "The server is healthy after 3 s."
  printf '[{"code":"e\0n","name":"English"},{"code":"ru","name":"Russian"}]' > "$FAKE_DOCKER/languages/1"
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_output --partial "is not the list of the languages"
}

@test "on a computer without a step output the check works, and without a program that it needs it starts nothing" {
  local tools="$BATS_TEST_TMPDIR/tools" tool
  run env -u GITHUB_OUTPUT bash "$LOCAL_ENVIRONMENT"
  assert_success
  assert_line "/api/v1/languages names 2 languages."
  : > "$FAKE_DOCKER/calls"
  : > "$GITHUB_OUTPUT"
  mkdir "$tools"
  for tool in bash env docker curl openssl; do ln -s "$(command -v "$tool")" "$tools/$tool"; done
  run env PATH="$tools" bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_output "The program jq is needed for this check; nothing is started."
  assert_equal "$(all_calls)" ""
  assert_equal "$(step_output)" "why=The program jq is needed for this check; nothing is started."
}

@test "a server that writes no log into its file fails the step with the logs and is removed, and a question that failed is not called a missing log" {
  local code said why
  while IFS='|' read -r code said why; do
    : > "$GITHUB_OUTPUT"
    : > "$FAKE_DOCKER/calls"
    echo "$code" > "$FAKE_DOCKER/compose-exec.code"
    printf '%s' "$said" > "$FAKE_DOCKER/compose-exec.out"
    run bash "$LOCAL_ENVIRONMENT"
    assert_failure
    assert_line "$why"
    assert_equal "$(all_calls)" "$UP"$'\n'"$WRITTEN"$'\n'"$LOGS"$'\n'"$DOWN"
    # The languages were not asked for, so nothing says that their answer was wrong.
    assert_equal "$(curl_calls /api/v1/languages)" 0
    assert_equal "$(step_output)" "waited=0"$'\n'"why=$why"$'\nremoved=true'
  done << 'CASES'
0|missing|The server has written no log into logs/server.log, so the search would find nothing.
1||Whether the server writes its log into logs/server.log could not be found out.
125|missing|Whether the server writes its log into logs/server.log could not be found out.
0|service "server" is not running|Whether the server writes its log into logs/server.log could not be found out.
CASES
}

@test "the question about the log looks at the file: a missing one, an empty one and a folder in its place are no log" {
  local question said
  run bash "$LOCAL_ENVIRONMENT"
  assert_success
  question=$(sed -n 's/^compose .* exec -T server sh -c //p' "$FAKE_DOCKER/calls")
  mkdir -p "$BATS_TEST_TMPDIR/home/logs"
  cd "$BATS_TEST_TMPDIR/home"
  assert_equal "$(sh -c "$question")" missing
  # A folder has a size too, and no line can be written into it.
  mkdir -p logs/server.log/inside
  assert_equal "$(sh -c "$question")" missing
  rm -r logs/server.log
  : > logs/server.log
  assert_equal "$(sh -c "$question")" missing
  echo '{}' > logs/server.log
  assert_equal "$(sh -c "$question")" written
  # Git Bash rewrites an argument that starts with the sign / before Docker gets it.
  refute_regex " $(sed -n '/ exec /p' "$FAKE_DOCKER/calls")" ' /'
}

@test "a command that fails without a word gives the summary its reason too, and a set that has started is removed" {
  local command number arguments started
  service_says health 1 down
  service_says health 2 '{"status":"UP"}'
  while IFS='|' read -r command number arguments started; do
    : > "$GITHUB_OUTPUT"
    : > "$FAKE_DOCKER/calls"
    : > "$FAKE_DOCKER/curl-calls"
    echo 1000 > "$FAKE_DOCKER/clock"
    run_failing "$command" "$number" "$arguments" "$LOCAL_ENVIRONMENT"
    assert_failure
    assert_line --regexp '^A command of local-environment[.]sh failed, in the line [0-9]+: .'
    assert_regex "$(sed -n 's/^why=//p' "$GITHUB_OUTPUT")" '^A command of local-environment[.]sh failed, in the line [0-9]+$'
    if [[ "$started" = yes ]]; then
      assert_equal "$(tail -n 1 "$FAKE_DOCKER/calls")" "$DOWN"
      assert_equal "$(tail -n 1 "$GITHUB_OUTPUT")" removed=true
    else
      assert_equal "$(all_calls)" ""
    fi
  done << 'CALLS'
openssl|1|"rand -hex 6"|no
openssl|1|"rand -hex 24"|no
date|1|*|yes
date|3|*|yes
sleep|1|*|yes
jq|1|length|yes
CALLS
}

@test "every failure that the script looks for before the removal ends in one place, the one that names the reason" {
  assert_equal "$(grep -c -E '(^|[^a-z])exit [1-9]' "$LOCAL_ENVIRONMENT")" 1
  assert_equal "$(sed -n '/^stop() {$/,/^}$/p' "$LOCAL_ENVIRONMENT" | grep -c -x '  exit 1')" 1
}

@test "a wrong answer about the languages fails the step with the answer and the logs" {
  local wrong
  for wrong in '' '[]' '{}' '[{"code":"ru","name":"Russian"}]' '[{"code":"en","name":""}]' '[{"code":"en"}]' '[{"code":"en","name":"English"},{"code":"","name":"X"}]' \
    '[{"code":"en","name":"Russian"},{"code":"ru","name":"English"}]' '[{"code":"en","name":"English"}]' '[{"code":"en","name":"English"},{"code":"en","name":"English"}]' \
    '[{"code":"ru","name":"Russian"},{"code":"en","name":"English"}]' '[{"code":"en","name":"English"},{"code":"ru","name":" "}]' \
    '[{"code":"en","name":"English"},{"code":"rus","name":"Russian"}]' '[{"code":"en","name":"English"},null]' '<html>en</html>' "$TWO$TWO" "$TWO oops" \
    '[{"code":"en","name":"English","extra":1},{"code":"ru","name":"Russian"}]' '[{"code":"en","name":"English"},{"code":"ru","name":"Russian","extra":null}]'; do
    : > "$GITHUB_OUTPUT"
    : > "$FAKE_DOCKER/calls"
    service_says languages 1 "$wrong"
    run bash "$LOCAL_ENVIRONMENT"
    assert_failure
    assert_line "The answer of /api/v1/languages is not the list of the languages that the migrations write: $wrong"
    assert_equal "$(all_calls)" "$UP"$'\n'"$WRITTEN"$'\n'"$LOGS"$'\n'"$DOWN"
    assert_equal "$(step_output)" $'waited=0\nwhy=The answer of /api/v1/languages is not the list of the languages that the migrations write\nremoved=true'
  done
}

@test "a right list with an HTTP error or a cut transfer fails the step" {
  service_says languages 1 "$TWO" 500
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_line "The answer of /api/v1/languages has the HTTP code 500: $TWO"
  service_says languages 1 "$TWO" 200 18
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_line "No whole answer from /api/v1/languages."
  service_says languages 1 down
  : > "$GITHUB_OUTPUT"
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  refute_output --partial "names 2 languages"
  assert_equal "$(step_output)" $'waited=0\nwhy=The server gave no right answer to /api/v1/languages.\nremoved=true'
}

@test "a set that is not removed fails the step, also after a right answer" {
  echo 1 > "$FAKE_DOCKER/compose-down.code"
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_line --regexp '^The removal of the set ilp-check-[0-9a-f]{12} is not confirmed[.]$'
  # The logs belong to a failure of the check itself.
  assert_equal "$(all_calls)" "$UP"$'\n'"$WRITTEN"$'\n'"$DOWN"
  assert_equal "$(step_output)" $'waited=0\nlanguages=2\nremoved=false\nwhy=The removal of the set is not confirmed.'
  # After a failure of the check itself its reason stays the only one.
  : > "$GITHUB_OUTPUT"
  service_says languages 1 '[]'
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_equal "$(step_output)" $'waited=0\nwhy=The answer of /api/v1/languages is not the list of the languages that the migrations write\nremoved=false'
}
