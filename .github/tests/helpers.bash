# Common preparation for the tests of the scripts in .github/scripts; bats-core loads it with: load helpers
# shellcheck disable=SC2034 # the checksums and the paths below are used by the test files
bats_load_library bats-support
bats_load_library bats-assert

# The scripts under test; the job Pipeline steps points these at broken copies to see that the tests fail on them.
FIND_IMAGE="${FIND_IMAGE:-$BATS_TEST_DIRNAME/../scripts/find-image.sh}"
PUBLISH_IMAGE="${PUBLISH_IMAGE:-$BATS_TEST_DIRNAME/../scripts/publish-image.sh}"
MOVE_DEVELOP_TAG="${MOVE_DEVELOP_TAG:-$BATS_TEST_DIRNAME/../scripts/move-develop-tag.sh}"
REGISTRY="${REGISTRY:-$BATS_TEST_DIRNAME/../scripts/registry.sh}"
CHOOSE_IMAGE="${CHOOSE_IMAGE:-$BATS_TEST_DIRNAME/../scripts/choose-image.sh}"
DEPLOY="${DEPLOY:-$BATS_TEST_DIRNAME/../scripts/deploy.sh}"
CHANGED_FILES="${CHANGED_FILES:-$BATS_TEST_DIRNAME/../scripts/changed-files.sh}"
CHECK_README="${CHECK_README:-$BATS_TEST_DIRNAME/../scripts/check-readme.sh}"
ALL_CHECKS="${ALL_CHECKS:-$BATS_TEST_DIRNAME/../scripts/all-checks.sh}"
NEW_ISSUES="${NEW_ISSUES:-$BATS_TEST_DIRNAME/../scripts/new-issues.sh}"
PULL_IMAGES="${PULL_IMAGES:-$BATS_TEST_DIRNAME/../scripts/pull-images.sh}"
CRITICAL_LIBRARIES="${CRITICAL_LIBRARIES:-$BATS_TEST_DIRNAME/../scripts/critical-libraries.sh}"
TAKE_LOGS="${TAKE_LOGS:-$BATS_TEST_DIRNAME/../scripts/take-logs.sh}"
SEND_LOGS="${SEND_LOGS:-$BATS_TEST_DIRNAME/../scripts/send-logs.sh}"
LOCAL_ENVIRONMENT="${LOCAL_ENVIRONMENT:-$BATS_TEST_DIRNAME/../scripts/local-environment.sh}"
COMPOSE="${COMPOSE:-$BATS_TEST_DIRNAME/../../docker-compose.yml}"
WRITE_TO_TEAMS="${WRITE_TO_TEAMS:-$BATS_TEST_DIRNAME/../scripts/write-to-teams.sh}"
EARLIER_IMAGE="${EARLIER_IMAGE:-$BATS_TEST_DIRNAME/../scripts/earlier-image.sh}"
BUILD_FILE="${BUILD_FILE:-$BATS_TEST_DIRNAME/../../build.gradle}"
JOIN_MUTATION="${JOIN_MUTATION:-$BATS_TEST_DIRNAME/../scripts/JoinMutation.java}"
RUN_SUMMARY="${RUN_SUMMARY:-$BATS_TEST_DIRNAME/../scripts/RunSummary.java}"
WORKFLOW="${WORKFLOW:-$BATS_TEST_DIRNAME/../workflows/checks.yml}"
LOGS_WORKFLOW="${LOGS_WORKFLOW:-$BATS_TEST_DIRNAME/../workflows/send-logs.yml}"
RETURN_WORKFLOW="${RETURN_WORKFLOW:-$BATS_TEST_DIRNAME/../workflows/return.yml}"

DIGEST_A="sha256:$(printf 'a%.0s' {1..64})"
DIGEST_B="sha256:$(printf 'b%.0s' {1..64})"

# not_prepared <what has not worked>: the test ends before it has looked at the script; broken-copies.sh knows such an end by these words.
not_prepared() {
  echo "NOT PREPARED: $1" >&2
  return 1
}

# Every test gets a folder of its own and its own values of the variables that the scripts read from the runner.
prepare_step() {
  export FAKE_DOCKER="$BATS_TEST_TMPDIR/fake"
  mkdir -p "$FAKE_DOCKER/bin" "$FAKE_DOCKER/inspect"
  touch "$FAKE_DOCKER/calls" "$FAKE_DOCKER/sleeps" "$FAKE_DOCKER/unexpected"
  # The fake sleep only writes down the pause, so no test waits and the length of the pause is checked.
  # shellcheck disable=SC2016 # the lines of the fake command keep their $ signs
  printf '%s\n' '#!/usr/bin/env bash' 'echo "$*" >> "$FAKE_DOCKER/sleeps"' \
    'if [[ -f "$FAKE_DOCKER/sleep-hook" ]]; then bash "$FAKE_DOCKER/sleep-hook"; fi' > "$FAKE_DOCKER/bin/sleep"
  chmod +x "$FAKE_DOCKER/bin/sleep"
  PATH="$FAKE_DOCKER/bin:$PATH"
  export IMAGE=ghcr.io/samitova-ekaterina/ilp-backend
  export GITHUB_SHA=0123456789abcdef0123456789abcdef01234567
  export GITHUB_OUTPUT="$BATS_TEST_TMPDIR/step-output"
  export RUNNER_TEMP="$BATS_TEST_TMPDIR"
  export GITHUB_REF_TYPE=branch
  export GITHUB_REF_NAME=develop
  unset FOUND
  touch "$GITHUB_OUTPUT"
}

# The fake docker command of the first layer; the second layer puts the real one behind a counter instead.
use_fake_docker() {
  cp "$BATS_TEST_DIRNAME/fake-docker/docker" "$FAKE_DOCKER/bin/docker"
  chmod +x "$FAKE_DOCKER/bin/docker"
}

# The fake git fetches nothing and gives the history of develop, newest first, from the file git-history:
# by default it is the commit of the run alone. A file git-<command>.code sets the exit code of that command.
use_fake_git() {
  echo "$GITHUB_SHA" > "$FAKE_DOCKER/git-history"
  touch "$FAKE_DOCKER/git-calls"
  # shellcheck disable=SC2016 # the lines of the fake command keep their $ signs
  printf '%s\n' '#!/usr/bin/env bash' 'echo "$*" >> "$FAKE_DOCKER/git-calls"' \
    'if [[ -f "$FAKE_DOCKER/git-$1.code" ]]; then exit "$(cat "$FAKE_DOCKER/git-$1.code")"; fi' \
    'case "$1" in fetch) ;; rev-list) cat "$FAKE_DOCKER/git-history" ;; *) echo "fake git: unexpected call: git $*" | tee -a "$FAKE_DOCKER/unexpected" >&2; exit 99 ;; esac' \
    > "$FAKE_DOCKER/bin/git"
  chmod +x "$FAKE_DOCKER/bin/git"
}

# The fake curl plays Render and the server for the deploy step and for the local environment; the fake clock moves with the pauses and with the calls.
use_fake_curl() {
  cp "$BATS_TEST_DIRNAME/fake-curl/curl" "$FAKE_DOCKER/bin/curl"
  chmod +x "$FAKE_DOCKER/bin/curl"
  mkdir -p "$FAKE_DOCKER/info" "$FAKE_DOCKER/readiness" "$FAKE_DOCKER/health" "$FAKE_DOCKER/languages"
  touch "$FAKE_DOCKER/curl-calls" "$FAKE_DOCKER/curl-arguments"
  echo 1000 > "$FAKE_DOCKER/clock"
  # shellcheck disable=SC2016 # the lines of the fake commands keep their $ signs
  printf '%s\n' '#!/usr/bin/env bash' \
    'if [[ "$*" != +%s ]]; then echo "fake date: unexpected call: date $*" | tee -a "$FAKE_DOCKER/unexpected" >&2; exit 99; fi' \
    'cat "$FAKE_DOCKER/clock"' > "$FAKE_DOCKER/bin/date"
  chmod +x "$FAKE_DOCKER/bin/date"
  # shellcheck disable=SC2016 # the line of the hook keeps its $ signs
  printf '%s\n' 'echo $(($(cat "$FAKE_DOCKER/clock") + $(tail -n 1 "$FAKE_DOCKER/sleeps"))) > "$FAKE_DOCKER/clock"' \
    > "$FAKE_DOCKER/sleep-hook"
}

# service_says <info, readiness, health or languages> <call number> <text> [<HTTP code> [<curl exit code>]]: the answer to that call, HTTP
# 200 unless given; later calls repeat the last answer; down: no answer; an exit code cuts the transfer after the text, like 18.
service_says() {
  printf '%s' "$3" > "$FAKE_DOCKER/$1/$2"
  if [[ -n "${4:-}" ]]; then echo "$4" > "$FAKE_DOCKER/$1/$2.code"; fi
  if [[ -n "${5:-}" ]]; then echo "$5" > "$FAKE_DOCKER/$1/$2.exit"; fi
}

# service_takes <info, readiness, health or languages> <seconds>: how long each answer of the fake server takes; the fake clock moves by it.
service_takes() { echo "$2" > "$FAKE_DOCKER/$1.delay"; }

# question_starts_late <info, readiness, health or languages> <call number> <seconds>: how late curl starts that question, and the later
# ones that repeat its answer; the fake clock moves by it, and --max-time does not count it.
question_starts_late() { echo "$3" > "$FAKE_DOCKER/$1/$2.start"; }

# info_naming <commit>: the answer of /actuator/info of a server built from that commit.
info_naming() { printf '{"build":{"name":"ilp-backend","version":"0.0.1-SNAPSHOT","commit":"%s"}}' "$1"; }

# render_says <curl exit code> <text>: what the fake Render answers to the deploy address.
render_says() {
  echo "$1" > "$FAKE_DOCKER/render.code"
  printf '%s' "$2" > "$FAKE_DOCKER/render.out"
}

# render_takes <seconds>: how long curl spends on retries before Render accepts the request; the fake clock moves by it.
render_takes() { echo "$1" > "$FAKE_DOCKER/render.delay"; }

# refuses <image>: the fake docker gives a refusal of the registry for this image.
refuses() { touch "$FAKE_DOCKER/refuses-$(tr '/:' '__' <<< "$1")"; }

# forget_compose_settings: a variable of the computer is stronger than the file of the settings and names what Compose reads.
forget_compose_settings() {
  unset ILP_DB_ADMIN_PASSWORD LIQUIBASE_COMMAND_PASSWORD ILP_APP_PASSWORD ILP_LIQUIBASE_CONTEXTS ILP_SERVER_PORT ILP_SERVER_IMAGE
  unset ILP_SITE_PORT ILP_FRONTEND_FOLDER ILP_KIBANA_PORT
  unset COMPOSE_PROJECT_NAME COMPOSE_FILE COMPOSE_PROFILES COMPOSE_ENV_FILES COMPOSE_DISABLE_ENV_FILE
}

curl_calls() { grep -c -e "$1" "$FAKE_DOCKER/curl-calls" || true; }
pauses() { grep -c . "$FAKE_DOCKER/sleeps" || true; }

# develop_history <commit>...: the commits of develop that the fake git gives, newest first.
develop_history() { printf '%s\n' "$@" > "$FAKE_DOCKER/git-history"; }

# answer <call number> <exit code> <text> <address>: what the fake docker says to that call of imagetools inspect;
# the call must ask about that address, otherwise the fake docker fails it and the test fails.
answer() {
  if [[ $# -ne 4 ]]; then
    echo "answer needs the call number, the exit code, the text and the address" >&2
    return 1
  fi
  printf '%s' "$3" > "$FAKE_DOCKER/inspect/$1.out"
  echo "$2" > "$FAKE_DOCKER/inspect/$1.code"
  echo "$4" > "$FAKE_DOCKER/inspect/$1.ref"
}

# What the real docker buildx prints for an image that exists: the checksum, and the address if it is not the commit of the run.
description() {
  printf 'Name:      %s\nMediaType: application/vnd.oci.image.manifest.v1+json\nDigest:    %s\n' "${2:-$IMAGE:$GITHUB_SHA}" "$1"
}

# An image shown without a checksum: the real docker buildx has not been seen to answer so, the scripts must not trust it.
no_checksum() { printf 'Name:      %s\nMediaType: application/vnd.oci.image.manifest.v1+json\n' "$1"; }

# What the real docker buildx prints when the registry has no such tag; the address is the argument.
missing() { echo "ERROR: $1: not found"; }

# What the real docker buildx prints when the registry answers with an error status, for example 503 Service Unavailable.
status_error() {
  echo "ERROR: unexpected status from HEAD request to https://ghcr.io/v2/samitova-ekaterina/ilp-backend/manifests/$GITHUB_SHA: $1"
}

calls_of() { grep -c -e "$1" "$FAKE_DOCKER/calls" || true; }
git_calls() { grep -c -e "$1" "$FAKE_DOCKER/git-calls" || true; }
step_output() { cat "$GITHUB_OUTPUT"; }

# run_failing <command> <call number> <pattern of its arguments> <script> [<argument>...]: runs the script with a command that fails without a text at
# that call. Only the calls that fit the pattern count, and every other call gets the command as it was.
run_failing() {
  local folder="$BATS_TEST_TMPDIR/failing" usual
  usual=$(command -v "$1")
  rm -rf "$folder"
  mkdir "$folder"
  cat > "$folder/$1" << FAKE
#!/usr/bin/env bash
if [[ "\$*" == $3 ]]; then
  echo >> "$folder/calls"
  # Bash counts by itself: the command that fails can be the one that counts lines.
  mapfile -t calls < "$folder/calls"
  if [[ "\${#calls[@]}" -eq $2 ]]; then exit 43; fi
fi
exec "$usual" "\$@"
FAKE
  chmod +x "$folder/$1"
  run env PATH="$folder:$PATH" bash "${@:4}"
}

# assert_named <script> [<end of the line>]: the failure of run_failing has ended the script, and the log names the line and the command.
assert_named() {
  assert_failure 43
  assert_line --regexp "^A command of ${1//./[.]} failed, in the line [0-9]+: .*${2:-}\$"
}

# After every test: a question about an address the test did not expect fails the test, also a test that waits for a failure,
# so a failure of the fake command itself never passes for a failure of the script.
check_fake_commands() {
  if [[ -s "$FAKE_DOCKER/unexpected" ]]; then
    echo "The fake commands were asked what the test did not expect:" >&2
    cat "$FAKE_DOCKER/unexpected" >&2
    return 1
  fi
}
