# Common preparation for the tests of the scripts in .github/scripts; bats-core loads it with: load helpers
# shellcheck disable=SC2034 # the checksums and the paths below are used by the test files
bats_load_library bats-support
bats_load_library bats-assert

# The scripts under test; the job Pipeline steps points these at broken copies to see that the tests fail on them.
FIND_IMAGE="${FIND_IMAGE:-$BATS_TEST_DIRNAME/../scripts/find-image.sh}"
PUBLISH_IMAGE="${PUBLISH_IMAGE:-$BATS_TEST_DIRNAME/../scripts/publish-image.sh}"

DIGEST_A="sha256:$(printf 'a%.0s' {1..64})"
DIGEST_B="sha256:$(printf 'b%.0s' {1..64})"

# Every test gets a folder of its own and its own values of the variables that the scripts read from the runner.
prepare_step() {
  export FAKE_DOCKER="$BATS_TEST_TMPDIR/fake"
  mkdir -p "$FAKE_DOCKER/bin" "$FAKE_DOCKER/inspect"
  touch "$FAKE_DOCKER/calls" "$FAKE_DOCKER/sleeps"
  # The fake sleep only writes down the pause, so no test waits and the length of the pause is checked.
  # shellcheck disable=SC2016 # the lines of the fake command keep their $ signs
  printf '%s\n' '#!/usr/bin/env bash' 'echo "$*" >> "$FAKE_DOCKER/sleeps"' \
    'if [ -f "$FAKE_DOCKER/sleep-hook" ]; then bash "$FAKE_DOCKER/sleep-hook"; fi' > "$FAKE_DOCKER/bin/sleep"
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

# The fake git answers the question about the newest commit of develop: by default it is the commit of the run.
use_fake_git() {
  echo "$GITHUB_SHA" > "$FAKE_DOCKER/git-head"
  touch "$FAKE_DOCKER/git-calls"
  # shellcheck disable=SC2016 # the lines of the fake command keep their $ signs
  printf '%s\n' '#!/usr/bin/env bash' 'echo "$*" >> "$FAKE_DOCKER/git-calls"' \
    'if [ -f "$FAKE_DOCKER/git.code" ]; then exit "$(cat "$FAKE_DOCKER/git.code")"; fi' \
    'printf "%s\trefs/heads/develop\n" "$(cat "$FAKE_DOCKER/git-head")"' > "$FAKE_DOCKER/bin/git"
  chmod +x "$FAKE_DOCKER/bin/git"
}

# answer <call number> <exit code> <text>: what the fake docker says to that call of imagetools inspect.
answer() {
  printf '%s' "$3" > "$FAKE_DOCKER/inspect/$1.out"
  echo "$2" > "$FAKE_DOCKER/inspect/$1.code"
}

# What the real docker buildx prints for an image that exists; the checksum is the argument.
description() {
  printf 'Name:      %s\nMediaType: application/vnd.oci.image.manifest.v1+json\nDigest:    %s\n' "$IMAGE:$GITHUB_SHA" "$1"
}

# What the real docker buildx prints when the registry answers with an error status, for example 503 Service Unavailable.
status_error() {
  echo "ERROR: unexpected status from HEAD request to https://ghcr.io/v2/samitova-ekaterina/ilp-backend/manifests/$GITHUB_SHA: $1"
}

calls_of() { grep -c -e "$1" "$FAKE_DOCKER/calls" || true; }
git_calls() { grep -c -e "$1" "$FAKE_DOCKER/git-calls" || true; }
step_output() { cat "$GITHUB_OUTPUT"; }
