#!/usr/bin/env bats
# The build of the image with the real docker: an image that is already on the machine is used when its registry does not answer.

setup() {
  load helpers
  # Port 9 of the machine itself: nothing answers there.
  base=localhost:9/base:1
  cd "$BATS_TEST_TMPDIR" || return 1
}

teardown() { docker image rm --force "$base" localhost:9/built:1 > /dev/null 2>&1 || true; }

@test "a build starts from an image on the machine although the registry does not answer" {
  printf 'FROM scratch\nLABEL part=base\n' | docker build --quiet --tag "$base" -
  run docker pull --quiet "$base"
  assert_failure
  printf 'FROM %s\nLABEL layer=second\n' "$base" | docker build --quiet --tag localhost:9/built:1 -
  assert_equal "$(docker image inspect --format '{{ index .Config.Labels "part" }}' localhost:9/built:1)" base
}

@test "a build from an image that is nowhere fails" {
  run bash -c "echo 'FROM localhost:9/missing:1' | docker build --quiet -"
  assert_failure
}
