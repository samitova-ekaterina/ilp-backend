#!/usr/bin/env bats
# The build of the image with the real docker: an image that is already on the machine is used when its registry does not answer.

setup() {
  load helpers
  # Port 9 of the machine itself: nothing answers there. The names are new for every test, so no image of anyone else is touched.
  registry=localhost:9
  tag="$(basename "$BATS_RUN_TMPDIR" | tr -c 'A-Za-z0-9\n' - | sed 's/^-*//')-$BATS_TEST_NUMBER-$$"
  created=()
  cd "$BATS_TEST_TMPDIR" || return 1
}

teardown() {
  local image
  for image in "${created[@]}"; do docker image rm --force "$image" > /dev/null 2>&1 || true; done
}

@test "a build starts from an image on the machine although the registry does not answer" {
  local base="$registry/base:$tag" built="$registry/built:$tag"
  created+=("$base" "$built")
  printf 'FROM scratch\nLABEL part=base\n' | docker build --quiet --tag "$base" -
  run docker pull --quiet "$base"
  assert_failure
  printf 'FROM %s\nLABEL layer=second\n' "$base" | docker build --quiet --tag "$built" -
  assert_equal "$(docker image inspect --format '{{ index .Config.Labels "part" }}' "$built")" base
}

@test "a build from an image that is nowhere fails" {
  run bash -c "echo 'FROM $registry/missing:$tag' | docker build --quiet -"
  assert_failure
  # Not another failure, such as a machine without docker.
  assert_output --partial "failed to resolve source metadata for $registry/missing:$tag"
}
