#!/usr/bin/env bats
# The step that starts the set of docker-compose.yml and asks one request, with a fake docker, a fake curl and a fake clock.

setup() {
  load helpers
  prepare_step
  use_fake_docker
  use_fake_curl
  unset COMPOSE_PROJECT_NAME ILP_SERVER_PORT ILP_LIQUIBASE_CONTEXTS
  export ILP_SERVER_IMAGE=ilp-backend:local-check SERVICE=http://127.0.0.1:8080
  export ILP_DB_ADMIN_PASSWORD=old LIQUIBASE_COMMAND_PASSWORD=old ILP_APP_PASSWORD=old
  service_says health 1 '{"status":"UP"}'
  service_says languages 1 "$TWO"
}

teardown() { check_fake_commands; }

TWO='[{"code":"en","name":"English"},{"code":"ru","name":"Russian"}]'
UP='compose up --detach --pull never'
DOWN='compose down --volumes'
LOGS='compose ps --all
compose logs --no-color'

all_calls() { cat "$FAKE_DOCKER/calls"; }

@test "the set starts, answers and is removed" {
  service_says health 1 down
  service_says health 2 '{"status":"DOWN"}' 503
  service_says health 3 '{"status":"UP"}'
  run bash "$LOCAL_ENVIRONMENT"
  assert_success
  assert_line "The server is healthy after 6 s."
  assert_line "/api/v1/languages names 2 languages."
  assert_equal "$(all_calls)" "$UP"$'\n'"$DOWN"
  assert_equal "$(step_output)" $'waited=6\nlanguages=2\nremoved=true'
}

@test "every run has three new passwords of its own, each hidden in the log" {
  local first name password
  run bash "$LOCAL_ENVIRONMENT"
  assert_success
  first=$(grep PASSWORD "$FAKE_DOCKER/compose-up.env")
  for name in ILP_DB_ADMIN_PASSWORD LIQUIBASE_COMMAND_PASSWORD ILP_APP_PASSWORD; do
    password=$(sed -n "s/^$name=//p" <<< "$first")
    assert_regex "$password" '^[0-9a-f]{48}$'
    assert_line "::add-mask::$password"
    # Nowhere else in the log.
    assert_equal "$(grep -c -F "$password" <<< "$output")" 1
  done
  assert_equal "$(sed 's/^[^=]*=//' <<< "$first" | sort -u | wc -l)" 3
  run bash "$LOCAL_ENVIRONMENT"
  assert_equal "$(grep -h PASSWORD "$FAKE_DOCKER/compose-up.env" - <<< "$first" | sed 's/^[^=]*=//' | sort -u | wc -l)" 6
}

@test "the set has a name of its own, whatever name is set, so the data of a developer is not erased, and the image is the one of the job" {
  export COMPOSE_PROJECT_NAME=ilp
  run bash "$LOCAL_ENVIRONMENT"
  assert_success
  for call in up down; do
    assert_equal "$(grep -c -x -e 'COMPOSE_PROJECT_NAME=ilp-check' -e 'ILP_SERVER_IMAGE=ilp-backend:local-check' "$FAKE_DOCKER/compose-$call.env")" 2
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
  assert_equal "$(step_output)" "removed=true"
}

@test "a server that does not become healthy within three minutes fails the step with its last answer and the logs" {
  service_says health 1 '{"status":"DOWN"}' 503
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_line "The server did not become healthy within 180 seconds. Its last answer:"
  assert_line 'The answer of /actuator/health has the HTTP code 503: {"status":"DOWN"}'
  assert_line "The logs of the services (fake)"
  assert_equal "$(pauses)" 60
  assert_equal "$(curl_calls /api/v1/languages)" 0
  assert_equal "$(step_output)" "removed=true"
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
  # With the pauses the 15th question is the first to end after 180 seconds; one more reads the last answer.
  assert_equal "$(curl_calls /actuator/health)" 16
}

@test "on a computer without a step output the check works, and without a program that it needs it starts nothing" {
  local tools="$BATS_TEST_TMPDIR/tools" tool
  run env -u GITHUB_OUTPUT bash "$LOCAL_ENVIRONMENT"
  assert_success
  assert_line "/api/v1/languages names 2 languages."
  : > "$FAKE_DOCKER/calls"
  mkdir "$tools"
  for tool in bash env docker curl openssl; do ln -s "$(command -v "$tool")" "$tools/$tool"; done
  run env PATH="$tools" bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_output "The program jq is needed for this check; nothing is started."
  assert_equal "$(all_calls)" ""
}

@test "a wrong answer about the languages fails the step with the answer and the logs" {
  local wrong
  for wrong in '' '[]' '{}' '[{"code":"ru","name":"Russian"}]' '[{"code":"en","name":""}]' '[{"code":"en"}]' '[{"code":"en","name":"English"},{"code":"","name":"X"}]' \
    '[{"code":"en","name":"English"},{"code":"rus","name":"Russian"}]' '[{"code":"en","name":"English"},null]' '<html>en</html>' "$TWO$TWO" "$TWO oops"; do
    : > "$GITHUB_OUTPUT"
    : > "$FAKE_DOCKER/calls"
    service_says languages 1 "$wrong"
    run bash "$LOCAL_ENVIRONMENT"
    assert_failure
    assert_line "The answer of /api/v1/languages is not a list of languages with English in it: $wrong"
    assert_equal "$(all_calls)" "$UP"$'\n'"$LOGS"$'\n'"$DOWN"
    assert_equal "$(step_output)" $'waited=0\nremoved=true'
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
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  refute_output --partial "names 2 languages"
}

@test "a set that is not removed fails the step, also after a right answer" {
  echo 1 > "$FAKE_DOCKER/compose-down.code"
  run bash "$LOCAL_ENVIRONMENT"
  assert_failure
  assert_line "The set was not removed."
  assert_equal "$(step_output)" $'waited=0\nlanguages=2'
}
