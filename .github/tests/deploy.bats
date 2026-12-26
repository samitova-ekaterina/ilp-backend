#!/usr/bin/env bats
# The first layer: the step that deploys the chosen image on Render, with a fake curl that plays Render and the server
# and a fake clock that moves only with the pauses.

setup() {
  load helpers
  prepare_step
  use_fake_curl
  export COMMIT="$GITHUB_SHA" ADDRESS="$IMAGE@$DIGEST_A" SERVICE=https://ilp-backend.example.test
  export DEPLOY_HOOK="https://api.render.com/deploy/srv-abc123?key=Fake_key-42"
  render_says 0 '{"deploy":{"id":"dep-test1"}}'
  service_says info 1 "$(info_naming "$OLDER")"
  service_says readiness 1 '{"status":"UP"}'
  service_says health 1 '{"status":"UP"}'
}

teardown() {
  check_fake_commands
}

OLDER=2222222222222222222222222222222222222222
ENCODED="ghcr.io%2Fsamitova-ekaterina%2Filp-backend%40sha256%3A$(printf 'a%.0s' {1..64})"

@test "the image is deployed by its checksum, and the step waits until the new version answers" {
  service_says info 3 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_success
  assert_equal "$(curl_calls '^POST ')" 1
  assert_equal "$(curl_calls "^POST $DEPLOY_HOOK&imgURL=$ENCODED\$")" 1
  assert_equal "$(cat "$FAKE_DOCKER/sleeps")" 30
  assert_output --partial "Render accepted the deployment of $ADDRESS as dep-test1."
  assert_output --partial "The new version answers after 30 s"
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nwaited=30\nhealth=UP'
}

@test "a service that already runs the chosen commit is not deployed again" {
  service_says info 1 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_success
  assert_equal "$(curl_calls '^POST ')" 0
  assert_output --partial "The service already runs the commit $GITHUB_SHA; Render is not asked to deploy it again."
  assert_equal "$(step_output)" $'deploy=already\nwaited=0\nhealth=UP'
}

@test "a return asks Render also when the service already runs the chosen commit: another deployment can still be under way" {
  service_says info 1 "$(info_naming "$GITHUB_SHA")"
  ASK_ALWAYS=true run bash "$DEPLOY"
  assert_success
  assert_equal "$(curl_calls '^POST ')" 1
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nwaited=0\nhealth=UP'
}

@test "a service that runs the commit but is not ready yet is waited for, not deployed again" {
  service_says info 1 "$(info_naming "$GITHUB_SHA")"
  service_says readiness 1 '{"status":"OUT_OF_SERVICE"}'
  service_says readiness 2 '{"status":"UP"}'
  run bash "$DEPLOY"
  assert_success
  assert_equal "$(curl_calls '^POST ')" 0
  assert_equal "$(step_output)" $'deploy=already\nwaited=30\nhealth=UP'
}

@test "a new version that does not answer within 20 minutes fails the step after 40 pauses of 30 seconds" {
  run bash "$DEPLOY"
  assert_failure
  assert_output --partial "The new version did not answer within 20 minutes; when it does not start, Render keeps the version before."
  assert_equal "$(curl_calls '^POST ')" 1
  assert_equal "$(pauses)" 40
  assert_equal "$(grep -c -v -x 30 "$FAKE_DOCKER/sleeps")" 0
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nlate=true'
}

@test "the 20 minutes count from the request that Render accepted, not from the time before the retries of curl" {
  render_takes 330
  service_says info 32 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_success
  assert_equal "$(pauses)" 30
  assert_output --partial "The new version answers after 900 s"
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nwaited=900\nhealth=UP'
}

@test "a server that does not answer, or answers with a page that is not JSON, is waited for like an older version" {
  service_says info 1 down
  service_says info 2 '<html><body>Service starting</body></html>'
  service_says info 3 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_success
  assert_equal "$(curl_calls '^POST ')" 1
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nwaited=30\nhealth=UP'
}

@test "a readiness check that answers UP with an HTTP error, a cut transfer, text after the JSON or nothing is not taken for ready" {
  service_says info 2 "$(info_naming "$GITHUB_SHA")"
  service_says readiness 1 '{"status":"UP"}' 503
  service_says readiness 2 '{"status":"UP"}' 200 18
  service_says readiness 3 '{"status":"UP"}oops'
  service_says readiness 4 ''
  service_says readiness 5 '{"status":"UP"}'
  run bash "$DEPLOY"
  assert_success
  assert_equal "$(curl_calls '/actuator/health/readiness$')" 5
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nwaited=120\nhealth=UP'
}

@test "an answer of /actuator/info with an HTTP error, a cut transfer or text after the JSON does not name the commit" {
  service_says info 2 "$(info_naming "$GITHUB_SHA")" 503
  service_says info 3 "$(info_naming "$GITHUB_SHA")" 200 18
  service_says info 4 "$(info_naming "$GITHUB_SHA")oops"
  service_says info 5 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_success
  assert_equal "$(curl_calls '/actuator/health/readiness$')" 1
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nwaited=90\nhealth=UP'
}

@test "an answer with a zero byte in it names no commit, is not ready and gives no deployment number" {
  render_says 0 ''
  printf '{"deploy":{"id":"dep-a\0b"}}' > "$FAKE_DOCKER/render.out"
  printf '{"build":{"commit":"%s\0%s"}}' "${COMMIT:0:20}" "${COMMIT:20}" > "$FAKE_DOCKER/info/1"
  service_says info 2 "$(info_naming "$COMMIT")"
  printf '{"status":"U\0P"}' > "$FAKE_DOCKER/readiness/1"
  service_says readiness 2 '{"status":"UP"}'
  printf '{"status":"U\0P"}' > "$FAKE_DOCKER/health/1"
  run bash "$DEPLOY"
  assert_success
  refute_output --partial "dep-a"
  assert_line "The overall health of the server: not read."
  assert_equal "$(curl_calls 'POST ')" 1
  assert_equal "$(pauses)" 1
}

@test "a commit, a status or a deployment number that only Bash would read as the right one is not taken for it" {
  local sign before after
  for sign in 'x\u0000' 'x\n' '\u0000x' '\nx'; do
    # The letter x marks the text itself: the sign stands after it or before it.
    before=${sign%x*}
    after=${sign##*x}
    : > "$GITHUB_OUTPUT"
    : > "$FAKE_DOCKER/curl-calls"
    echo 1000 > "$FAKE_DOCKER/clock"
    render_says 0 "{\"deploy\":{\"id\":\"${before}dep-test1$after\"}}"
    service_says info 1 "$(info_naming "$before$COMMIT$after")"
    service_says info 2 "$(info_naming "$before$COMMIT$after")"
    service_says info 3 "$(info_naming "$COMMIT")"
    service_says readiness 1 "{\"status\":\"${before}UP$after\"}"
    service_says readiness 2 '{"status":"UP"}'
    service_says health 1 "{\"status\":\"${before}UP$after\"}"
    run bash "$DEPLOY"
    assert_success
    assert_equal "$(curl_calls '^POST ')" 1
    assert_equal "$(step_output)" $'deploy=requested\nwaited=60\nhealth=unknown'
  done
}

@test "a server that names the chosen commit with an HTTP error is asked to deploy, not taken for running it" {
  service_says info 1 "$(info_naming "$GITHUB_SHA")" 503
  service_says info 2 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_success
  assert_equal "$(curl_calls '^POST ')" 1
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nwaited=0\nhealth=UP'
}

@test "an answer that would come after the end of the 20 minutes does not count, and no question gets more than the time left" {
  service_takes info 12
  service_takes readiness 15
  service_says info 30 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_failure
  assert_output --partial "The new version did not answer within 20 minutes"
  assert_equal "$(cat "$FAKE_DOCKER/clock")" 2212
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nlate=true'
}

@test "an answer that comes right before the end of the 20 minutes counts" {
  service_takes info 5
  service_takes readiness 4
  service_says info 36 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_success
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nwaited=1199\nhealth=UP'
}

@test "a readiness answer that ends after the 20 minutes because curl started the question late does not count" {
  service_takes info 5
  question_starts_late readiness 1 2
  service_takes readiness 4
  service_says info 36 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_failure
  assert_output --partial "The new version answered only after 1201 s, later than 20 minutes: the answer does not count, and the tag develop stays."
  assert_equal "$(grep -e '/actuator/health/readiness$' "$FAKE_DOCKER/curl-arguments" | grep -c -e '--max-time 5 ')" 1
  assert_equal "$(cat "$FAKE_DOCKER/clock")" 2206
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nlate=true'
}

@test "an answer of /actuator/info that ends after the 20 minutes because curl started the question late does not count" {
  service_takes info 4
  question_starts_late info 1 1
  service_says info 36 "$(info_naming "$GITHUB_SHA")"
  question_starts_late info 36 7
  run bash "$DEPLOY"
  assert_failure
  assert_output --partial "The new version did not answer within 20 minutes"
  assert_equal "$(curl_calls '/actuator/health/readiness$')" 0
  assert_equal "$(cat "$FAKE_DOCKER/clock")" 2206
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nlate=true'
}

@test "an answer that ends exactly at the end of the 20 minutes counts, also after a late start of curl" {
  service_takes info 5
  question_starts_late readiness 1 1
  service_takes readiness 4
  service_says info 36 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_success
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nwaited=1200\nhealth=UP'
}

@test "the last pause ends with the 20 minutes, and no question starts after them" {
  service_takes info 1
  run bash "$DEPLOY"
  assert_failure
  assert_equal "$(pauses)" 39
  assert_equal "$(tail -n 1 "$FAKE_DOCKER/sleeps")" 21
  assert_equal "$(curl_calls '/actuator/info$')" 40
  assert_equal "$(cat "$FAKE_DOCKER/clock")" 2201
}

@test "a command that fails without a word while the step waits ends the step: it is neither an answer nor the end of the 20 minutes" {
  local command number
  # The first call of date stands before the first question, the second one in it, the third one after it.
  while read -r command number; do
    : > "$GITHUB_OUTPUT"
    run_failing "$command" "$number" '*' "$DEPLOY"
    assert_named deploy.sh
    assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1'
  done << 'CALLS'
date 1
date 3
sleep 1
CALLS
  # The version answers at once, and the time that it took cannot be read: the calls stand before the wait, in each of the two questions and after it.
  : > "$GITHUB_OUTPUT"
  : > "$FAKE_DOCKER/curl-calls"
  service_says info 1 "$(info_naming "$GITHUB_SHA")"
  run_failing date 4 '*' "$DEPLOY"
  assert_named deploy.sh
  assert_equal "$(step_output)" 'deploy=already'
}

@test "a request that Render has accepted is told to the summary also when its number cannot be read, and one that was not sent is not" {
  local always
  service_says info 1 "$(info_naming "$GITHUB_SHA")"
  for always in true ''; do
    if [[ -z "$always" ]]; then service_says info 1 "$(info_naming "$OLDER")"; fi
    : > "$GITHUB_OUTPUT"
    : > "$FAKE_DOCKER/curl-calls"
    ASK_ALWAYS="$always" run_failing jq 1 '"-r .deploy"*' "$DEPLOY"
    assert_named deploy.sh
    assert_equal "$(curl_calls '^POST ') $(step_output)" "1 deploy=requested"
    : > "$GITHUB_OUTPUT"
    : > "$FAKE_DOCKER/curl-calls"
    ASK_ALWAYS="$always" run_failing jq 1 '-rn*' "$DEPLOY"
    assert_named deploy.sh
    assert_equal "$(curl_calls '^POST ') $(step_output)" "0 "
  done
}

@test "a refusal of Render fails the step and says that the deployment is not confirmed" {
  render_says 22 ''
  echo 503 > "$FAKE_DOCKER/render.http"
  run bash "$DEPLOY"
  assert_failure
  assert_output --partial "Render did not confirm the deployment (curl exit code 22, HTTP code 503); whether a deployment started is not known."
  assert_equal "$(curl_calls '/actuator/info$')" 1
  assert_equal "$(pauses)" 0
  assert_equal "$(step_output)" "deploy=unconfirmed"
}

@test "Render confirms with a code of success only: a redirect with the same answer is not one" {
  local code
  for code in 302 199 300; do
    : > "$GITHUB_OUTPUT"
    echo "$code" > "$FAKE_DOCKER/render.http"
    run bash "$DEPLOY"
    assert_failure
    assert_output --partial "Render did not confirm the deployment (curl exit code 0, HTTP code $code); whether a deployment started is not known."
    assert_equal "$(step_output)" "deploy=unconfirmed"
  done
  # An answer that was cut is no confirmation, whatever its code.
  render_says 18 ''
  echo 200 > "$FAKE_DOCKER/render.http"
  run bash "$DEPLOY"
  assert_failure
  assert_output --partial "Render did not confirm the deployment (curl exit code 18, HTTP code 200)"
  render_says 0 '{"deploy":{"id":"dep-test1"}}'
  service_says info 2 "$(info_naming "$GITHUB_SHA")"
  for code in 200 202; do
    : > "$GITHUB_OUTPUT"
    # The first question finds the older commit again.
    : > "$FAKE_DOCKER/curl-calls"
    echo "$code" > "$FAKE_DOCKER/render.http"
    run bash "$DEPLOY"
    assert_success
    assert_line "Render accepted the deployment of $ADDRESS as dep-test1."
  done
}

@test "the call to Render is a POST that fails on an error status and is tried again on overload and lost connections, no try after 5 minutes" {
  service_says info 3 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_success
  assert_equal "$(grep -c -e ' --data ' "$FAKE_DOCKER/curl-arguments")" 1
  assert_equal "$(grep -c -e '--fail --max-time 60 --retry 3 --retry-delay 30 --retry-max-time 300 --retry-connrefused --write-out .n%{http_code} --data ' "$FAKE_DOCKER/curl-arguments")" 1
}

@test "the time limit of the job Deploy to Render holds the request with its retries, the 20 minutes and ten minutes more" {
  local workflow="$BATS_TEST_DIRNAME/../workflows/checks.yml" limit wait try retries needed
  limit=$(awk '/^  [a-z-]+:$/ { job = $1 } job == "deploy:" && /^    timeout-minutes:/ { print $2 }' "$workflow")
  wait=$(sed -n 's/^wait_seconds=\([0-9][0-9]*\)$/\1/p' "$DEPLOY")
  try=$(sed -n 's/^try_seconds=\([0-9][0-9]*\)$/\1/p' "$DEPLOY")
  retries=$(sed -n 's/^retry_seconds=\([0-9][0-9]*\)$/\1/p' "$DEPLOY")
  if [[ ! "$limit" =~ ^[0-9]+$ || ! "$wait" =~ ^[0-9]+$ || ! "$try" =~ ^[0-9]+$ || ! "$retries" =~ ^[0-9]+$ ]]; then
    fail "Not found: the time limit of the job deploy in checks.yml or wait_seconds, try_seconds, retry_seconds in deploy.sh"
  fi
  # A last try may begin when the retries end and take a whole try; ten minutes are for the choice, the tag and the setup.
  needed=$((retries + try + wait + 600))
  if ((limit * 60 < needed)); then
    fail "The job Deploy to Render may run $limit minutes, but it needs up to $needed seconds"
  fi
}

@test "the deploy address with its key never goes to the log, also when Render refuses" {
  service_says info 3 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_success
  refute_output --partial "Fake_key-42"
  render_says 7 ''
  : > "$GITHUB_OUTPUT"
  service_says info 1 "$(info_naming "$OLDER")"
  rm "$FAKE_DOCKER/info/3"
  run bash "$DEPLOY"
  assert_failure
  refute_output --partial "Fake_key-42"
}

@test "a missing secret fails the step before Render is asked" {
  export DEPLOY_HOOK=""
  run bash "$DEPLOY"
  assert_failure
  assert_output --partial "The secret RENDER_DEPLOY_HOOK is missing or is not a deploy address of Render; nothing is deployed."
  assert_equal "$(curl_calls '^POST ')" 0
  assert_equal "$(step_output)" ""
}

@test "an address that is not a deploy address of Render is never called" {
  export DEPLOY_HOOK="https://example.test/deploy/srv-abc123?key=Fake_key-42"
  run bash "$DEPLOY"
  assert_failure
  assert_equal "$(curl_calls '^POST ')" 0
  export DEPLOY_HOOK="https://api.render.com/deploy/srv-abc123?key=Fake_key-42&imgURL=other"
  run bash "$DEPLOY"
  assert_failure
  assert_equal "$(curl_calls '^POST ')" 0
}

@test "an answer of Render without a deployment number still counts, and a number of another form is not printed" {
  render_says 0 '{"deploy":{"id":"dep-1; echo x"}}'
  service_says info 3 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_success
  assert_output --partial "Render accepted the deployment of $ADDRESS."
  refute_output --partial "echo x"
  assert_equal "$(step_output)" $'deploy=requested\nwaited=30\nhealth=UP'
}

@test "the overall health is reported, not judged" {
  service_says info 3 "$(info_naming "$GITHUB_SHA")"
  service_says health 1 '{"status":"DOWN"}' 503
  run bash "$DEPLOY"
  assert_success
  assert_output --partial "The overall health of the server: DOWN."
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nwaited=30\nhealth=DOWN'
}

@test "an overall health that is not read is reported as unknown" {
  service_says info 3 "$(info_naming "$GITHUB_SHA")"
  service_says health 1 down
  run bash "$DEPLOY"
  assert_success
  assert_output --partial "The overall health of the server: not read."
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nwaited=30\nhealth=unknown'
}

@test "an overall health with an HTTP code other than 200 or 503 is reported as not read" {
  service_says info 3 "$(info_naming "$GITHUB_SHA")"
  service_says health 1 '{"status":"UP"}' 404
  run bash "$DEPLOY"
  assert_success
  assert_output --partial "The overall health of the server: not read."
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nwaited=30\nhealth=unknown'
}

@test "an overall health with text after the JSON is reported as not read" {
  service_says info 3 "$(info_naming "$GITHUB_SHA")"
  service_says health 1 '{"status":"UP"}oops'
  run bash "$DEPLOY"
  assert_success
  assert_output --partial "The overall health of the server: not read."
  assert_equal "$(step_output)" $'deploy=requested\nid=dep-test1\nwaited=30\nhealth=unknown'
}

@test "an answer of Render with text after the JSON counts, but its deployment number is not printed" {
  render_says 0 '{"deploy":{"id":"dep-abc"}}oops'
  service_says info 3 "$(info_naming "$GITHUB_SHA")"
  run bash "$DEPLOY"
  assert_success
  assert_output --partial "Render accepted the deployment of $ADDRESS."
  assert_equal "$(step_output)" $'deploy=requested\nwaited=30\nhealth=UP'
}

@test "no chosen image stops the step before any question" {
  export COMMIT=""
  run bash "$DEPLOY"
  assert_failure
  assert_output --partial "The step got no image to deploy; nothing is deployed."
  assert_equal "$(curl_calls .)" 0
}

@test "an image of another place in the registry is not deployed" {
  export ADDRESS="ghcr.io/someone-else/ilp-backend@$DIGEST_A"
  run bash "$DEPLOY"
  assert_failure
  assert_equal "$(curl_calls .)" 0
}
