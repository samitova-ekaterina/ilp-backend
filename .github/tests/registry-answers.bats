#!/usr/bin/env bats
# The second layer: the step that looks for the image and the shared rule that reads a checksum run the real docker buildx
# against WireMock playing the registry.

# A request without a prepared answer gets this stub: the unusual code 418, never the 404 that means "no image".
NO_STUB=0f0f0f0f-0000-4000-8000-000000000418
MANIFEST_STUB=0f0f0f0f-0000-4000-8000-000000000001

setup_file() {
  : "${WIREMOCK_JAR:?the job Pipeline steps downloads WireMock and sets WIREMOCK_JAR}"
  REAL_DOCKER=$(command -v docker)
  WIREMOCK_PORT=$(python3 -c 'import socket; s = socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])')
  export REAL_DOCKER WIREMOCK_PORT WIREMOCK="http://localhost:$WIREMOCK_PORT"
  mkdir -p "$BATS_FILE_TMPDIR/wiremock"
  # The descriptor 3 of bats is closed, otherwise bats waits for WireMock; teardown_file stops it, also after a failure.
  java -jar "$WIREMOCK_JAR" --port "$WIREMOCK_PORT" --root-dir "$BATS_FILE_TMPDIR/wiremock" --disable-banner \
    > "$BATS_FILE_TMPDIR/wiremock.log" 2>&1 3>&- &
  echo "$!" > "$BATS_FILE_TMPDIR/wiremock.pid"
  for _ in $(seq 1 60); do
    if curl -s -f "$WIREMOCK/__admin/health" > /dev/null; then return 0; fi
    sleep 0.5
  done
  cat "$BATS_FILE_TMPDIR/wiremock.log"
  return 1
}

teardown_file() {
  if [ -f "$BATS_FILE_TMPDIR/wiremock.pid" ]; then kill "$(cat "$BATS_FILE_TMPDIR/wiremock.pid")" || true; fi
}

setup() {
  load helpers
  prepare_step
  # The real docker behind a counter: every call is written down and then given to the real command.
  # shellcheck disable=SC2016 # the lines of the counter keep their $ signs
  printf '%s\n' '#!/usr/bin/env bash' 'echo "$*" >> "$FAKE_DOCKER/calls"' 'exec "$REAL_DOCKER" "$@"' > "$FAKE_DOCKER/bin/docker"
  chmod +x "$FAKE_DOCKER/bin/docker"
  export IMAGE="localhost:$WIREMOCK_PORT/ilp-backend"
  wiremock reset -X POST > /dev/null
  stub "{\"id\": \"$NO_STUB\", \"priority\": 100, \"request\": {\"method\": \"ANY\", \"urlPattern\": \".*\"}, \"response\": {\"status\": 418}}"
}

# A registry that is gone by the end of the test may have been gone also when the step asked it.
teardown() { wiremock health > /dev/null; }

# wiremock <address> [<options of curl>]: a question to WireMock itself, not to the registry it plays.
wiremock() { curl -s -f "$WIREMOCK/__admin/$1" "${@:2}" || not_prepared "WireMock has not answered to $1."; }

# stub <JSON> or stub with the JSON on the standard input: one more prepared answer of WireMock.
stub() {
  if [ "$#" -eq 0 ]; then set -- "$(cat)"; fi
  wiremock mappings -X POST -H 'Content-Type: application/json' -d "$1" > /dev/null
}

# manifest_answers <status> [headers as JSON] [body]: the answer of the registry to the address of this commit.
manifest_answers() {
  local headers="${2:-}"
  if [ -z "$headers" ]; then headers='{}'; fi
  jq -n --arg id "$MANIFEST_STUB" --arg url "/v2/ilp-backend/manifests/$GITHUB_SHA" --argjson status "$1" \
    --argjson headers "$headers" --arg body "${3:-}" \
    '{id: $id, request: {method: "ANY", url: $url}, response: {status: $status, headers: $headers, body: $body}}' | stub
}

error_body() { echo "{\"errors\": [{\"code\": \"$1\", \"message\": \"$2\"}]}"; }

# serve_image: the registry has an image under the address of this commit; prints the checksum of its manifest.
serve_image() {
  local config config_digest manifest digest headers
  config='{"architecture":"amd64","os":"linux","config":{},"rootfs":{"type":"layers","diff_ids":[]}}'
  config_digest="sha256:$(printf '%s' "$config" | sha256sum | cut -d ' ' -f 1)"
  manifest="{\"schemaVersion\":2,\"mediaType\":\"application/vnd.oci.image.manifest.v1+json\",\"config\":{\"mediaType\":\"application/vnd.oci.image.config.v1+json\",\"digest\":\"$config_digest\",\"size\":${#config}},\"layers\":[]}"
  digest="sha256:$(printf '%s' "$manifest" | sha256sum | cut -d ' ' -f 1)"
  headers="{\"Content-Type\": \"application/vnd.oci.image.manifest.v1+json\", \"Docker-Content-Digest\": \"$digest\"}"
  manifest_answers 200 "$headers" "$manifest"
  jq -n --arg url "/v2/ilp-backend/manifests/$digest" --argjson headers "$headers" --arg body "$manifest" \
    '{request: {method: "ANY", url: $url}, response: {status: 200, headers: $headers, body: $body}}' | stub
  jq -n --arg url "/v2/ilp-backend/blobs/$config_digest" --arg body "$config" \
    '{request: {method: "GET", url: $url}, response: {status: 200, body: $body}}' | stub
  echo "$digest"
}

# The check after every test: the step asked only what the test prepared.
assert_no_request_without_stub() {
  local journal
  journal=$(wiremock requests)
  assert_equal "$(jq --arg id "$NO_STUB" '[.requests[] | select(.wasMatched == false or .stubMapping.id == $id)] | length' <<< "$journal")" 0
}

refused_message="The registry refused three times to show the image of this commit; nothing is published."
silent_message="The registry did not answer whether the image of this commit exists; nothing is published."

@test "a test whose answer WireMock has not taken says that it has not been prepared" {
  WIREMOCK=http://localhost:1 run stub '{}'
  assert_failure 1
  assert_output "NOT PREPARED: WireMock has not answered to mappings."
  WIREMOCK=http://localhost:1 run teardown
  assert_failure 1
  assert_output "NOT PREPARED: WireMock has not answered to health."
}

@test "the registry has the image: it is found with one question" {
  config='{"architecture":"amd64","os":"linux","config":{},"rootfs":{"type":"layers","diff_ids":[]}}'
  config_digest="sha256:$(printf '%s' "$config" | sha256sum | cut -d ' ' -f 1)"
  manifest="{\"schemaVersion\":2,\"mediaType\":\"application/vnd.oci.image.manifest.v1+json\",\"config\":{\"mediaType\":\"application/vnd.oci.image.config.v1+json\",\"digest\":\"$config_digest\",\"size\":${#config}},\"layers\":[]}"
  digest="sha256:$(printf '%s' "$manifest" | sha256sum | cut -d ' ' -f 1)"
  headers="{\"Content-Type\": \"application/vnd.oci.image.manifest.v1+json\", \"Docker-Content-Digest\": \"$digest\"}"
  manifest_answers 200 "$headers" "$manifest"
  jq -n --arg url "/v2/ilp-backend/manifests/$digest" --argjson headers "$headers" --arg body "$manifest" \
    '{request: {method: "ANY", url: $url}, response: {status: 200, headers: $headers, body: $body}}' | stub
  jq -n --arg url "/v2/ilp-backend/blobs/$config_digest" --arg body "$config" \
    '{request: {method: "GET", url: $url}, response: {status: 200, body: $body}}' | stub
  run bash "$FIND_IMAGE"
  assert_success
  assert_equal "$(step_output)" "found=true"
  assert_equal "$(calls_of 'imagetools inspect')" 1
  assert_no_request_without_stub
}

@test "the registry answers 404: the real message of docker buildx is taken for a missing image" {
  manifest_answers 404 '{"Content-Type": "application/json"}' "$(error_body MANIFEST_UNKNOWN 'manifest unknown')"
  run bash "$FIND_IMAGE"
  assert_success
  assert_line "ERROR: $IMAGE:$GITHUB_SHA: not found"
  assert_equal "$(step_output)" "found=false"
  assert_equal "$(calls_of 'imagetools inspect')" 1
  assert_no_request_without_stub
}

@test "the registry answers 401 without the header of a login: refused three times" {
  manifest_answers 401
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$refused_message"
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of 'imagetools inspect')" 3
  assert_no_request_without_stub
}

@test "the registry answers 401 with the header of a login, as the registry of GitHub does: refused three times" {
  challenge="Bearer realm=\"$WIREMOCK/token\",service=\"fake-registry\",scope=\"repository:ilp-backend:pull\""
  manifest_answers 401 "$(jq -n --arg challenge "$challenge" '{"WWW-Authenticate": $challenge}')"
  stub '{"request": {"method": "ANY", "urlPath": "/token"}, "response": {"status": 200, "jsonBody": {"token": "fake-token"}}}'
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$refused_message"
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of 'imagetools inspect')" 3
  assert_no_request_without_stub
}

@test "the registry answers 403: refused three times" {
  manifest_answers 403 '{"Content-Type": "application/json"}' "$(error_body DENIED 'requested access to the resource is denied')"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$refused_message"
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of 'imagetools inspect')" 3
  assert_no_request_without_stub
}

@test "the registry answers 429: no answer after three questions" {
  manifest_answers 429 '{"Content-Type": "application/json"}' "$(error_body TOOMANYREQUESTS 'too many requests')"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$silent_message"
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of 'imagetools inspect')" 3
  assert_no_request_without_stub
}

@test "the registry answers 503: no answer after three questions" {
  manifest_answers 503
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$silent_message"
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of 'imagetools inspect')" 3
  assert_no_request_without_stub
}

@test "the registry breaks the connection: no answer after three questions" {
  stub "{\"id\": \"$MANIFEST_STUB\", \"request\": {\"method\": \"ANY\", \"url\": \"/v2/ilp-backend/manifests/$GITHUB_SHA\"}, \"response\": {\"fault\": \"CONNECTION_RESET_BY_PEER\"}}"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$silent_message"
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of 'imagetools inspect')" 3
  assert_no_request_without_stub
}

@test "the registry answers 503 and then 404: the second question finds that there is no image" {
  manifest_answers 503
  # The fake sleep runs this between the questions: the registry changes its answer only after the first question.
  {
    declare -f not_prepared wiremock stub
    echo "exec 2> '$FAKE_DOCKER/not-changed'"
    echo "stub '{\"request\": {\"method\": \"ANY\", \"url\": \"/v2/ilp-backend/manifests/$GITHUB_SHA\"}, \"response\": {\"status\": 404}}'"
  } > "$FAKE_DOCKER/sleep-hook"
  run bash "$FIND_IMAGE"
  # A change that WireMock has not taken is said here, where bats shows it: the output of the step holds it back.
  cat "$FAKE_DOCKER/not-changed" || true
  assert_success
  assert_equal "$(step_output)" "found=false"
  assert_equal "$(calls_of 'imagetools inspect')" 2
  assert_equal "$(cat "$FAKE_DOCKER/sleeps")" "30"
  assert_no_request_without_stub
}

@test "the shared rule reads the checksum from the real answer of docker buildx" {
  digest=$(serve_image)
  # shellcheck source=../scripts/registry.sh
  source "$REGISTRY"
  run digest_of "$IMAGE:$GITHUB_SHA"
  assert_success
  assert_output "$digest"
  assert_equal "$(calls_of 'imagetools inspect')" 1
  assert_no_request_without_stub
}

@test "the shared rule tells the real answer 404 of docker buildx from the other answers" {
  manifest_answers 404 '{"Content-Type": "application/json"}' "$(error_body MANIFEST_UNKNOWN 'manifest unknown')"
  # shellcheck source=../scripts/registry.sh
  source "$REGISTRY"
  run digest_of "$IMAGE:$GITHUB_SHA"
  assert_equal "$status" 2
  assert_output ""
  assert_no_request_without_stub
}

@test "the shared rule takes the real answer 503 of docker buildx for an unclear one" {
  manifest_answers 503
  # shellcheck source=../scripts/registry.sh
  source "$REGISTRY"
  run digest_of "$IMAGE:$GITHUB_SHA"
  assert_equal "$status" 1
  assert_output --partial "503 Service Unavailable"
  assert_no_request_without_stub
}
