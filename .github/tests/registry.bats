#!/usr/bin/env bats
# The first layer: the shared rules for the answers of the registry, one answer per test, with the fake docker command.

setup() {
  load helpers
  prepare_step
  use_fake_docker
  # shellcheck source=../scripts/registry.sh
  source "$REGISTRY"
}

teardown() {
  check_fake_commands
}

# write_version: the write of the version v0.1.0 to the image with the checksum A, as the step that publishes asks it.
write_version() { write_tag "$IMAGE:v0.1.0" "$IMAGE@$DIGEST_A" v0.1.0 "the version v0.1.0" "the image of the commit"; }

@test "a checksum that the registry shows is given back" {
  answer 1 0 "$(description "$DIGEST_A" "$IMAGE:develop")" "$IMAGE:develop"
  run digest_of "$IMAGE:develop"
  assert_success
  assert_output "$DIGEST_A"
}

@test "the answer that there is no such tag is told apart from the other answers" {
  answer 1 1 "$(missing "$IMAGE:develop")" "$IMAGE:develop"
  run digest_of "$IMAGE:develop"
  assert_equal "$status" 2
  assert_output ""
}

@test "the answer that another tag is missing is unclear" {
  answer 1 1 "$(missing "$IMAGE:latest")" "$IMAGE:develop"
  run digest_of "$IMAGE:develop"
  assert_equal "$status" 1
  assert_output "ERROR: $IMAGE:latest: not found"
}

@test "an error of the registry is unclear, and the answer goes to the log" {
  answer 1 1 "$(status_error '503 Service Unavailable')" "$IMAGE:develop"
  run digest_of "$IMAGE:develop"
  assert_equal "$status" 1
  assert_output --partial "503 Service Unavailable"
}

@test "an image shown without a checksum is told apart, and the answer goes to the log" {
  answer 1 0 "$(no_checksum "$IMAGE:develop")" "$IMAGE:develop"
  run digest_of "$IMAGE:develop"
  assert_equal "$status" 3
  assert_output --partial "Name:      $IMAGE:develop"
}

@test "a checksum of another form is taken for no checksum" {
  answer 1 0 "$(description sha256:abc "$IMAGE:develop")" "$IMAGE:develop"
  run digest_of "$IMAGE:develop"
  assert_equal "$status" 3
}

@test "a tag shown on the image after the write is done, and the start of the write is marked first" {
  answer 1 0 "$(description "$DIGEST_A" "$IMAGE:v0.1.0")" "$IMAGE:v0.1.0"
  run write_version
  assert_success
  assert_output ""
  assert_equal "$(calls_of "^buildx imagetools create --prefer-index=false --tag $IMAGE:v0.1.0 $IMAGE@$DIGEST_A\$")" 1
  assert_equal "$(step_output)" "attempt=v0.1.0"
}

@test "a failed write says that it is not known where the tag stands and asks nothing more" {
  echo 1 > "$FAKE_DOCKER/create.code"
  run write_version
  assert_failure
  assert_output "The write of the version v0.1.0 failed; whether it names the image of the commit is not known."
  assert_equal "$(calls_of 'imagetools inspect')" 0
  assert_equal "$(step_output)" "attempt=v0.1.0"
}

@test "an error when the tag is read after the write says that it is not known where the tag stands" {
  answer 1 1 "$(status_error '503 Service Unavailable')" "$IMAGE:v0.1.0"
  run write_version
  assert_failure
  assert_output --partial "The version v0.1.0 was written, but the registry did not show it afterwards; whether it names the image of the commit is not known."
  refute_output --partial "does not name"
  assert_equal "$(step_output)" "attempt=v0.1.0"
}

@test "the answer after the write that there is no such tag says that it is not known where the tag stands" {
  answer 1 1 "$(missing "$IMAGE:v0.1.0")" "$IMAGE:v0.1.0"
  run write_version
  assert_failure
  assert_output "The version v0.1.0 was written, but the registry did not show it afterwards; whether it names the image of the commit is not known."
  assert_equal "$(step_output)" "attempt=v0.1.0"
}

@test "a tag shown without a checksum after the write is not taken for a tag on another image" {
  answer 1 0 "$(no_checksum "$IMAGE:v0.1.0")" "$IMAGE:v0.1.0"
  run write_version
  assert_failure
  assert_output --partial "The version v0.1.0 was written, but the registry showed it without a checksum afterwards; whether it names the image of the commit is not known."
  refute_output --partial "does not name"
  assert_equal "$(step_output)" "attempt=v0.1.0"
}

@test "another checksum after the write says which image the tag names" {
  answer 1 0 "$(description "$DIGEST_B" "$IMAGE:v0.1.0")" "$IMAGE:v0.1.0"
  run write_version
  assert_failure
  assert_output "The version v0.1.0 does not name the image of the commit after the write: '$IMAGE@$DIGEST_B'."
  assert_equal "$(step_output)" "attempt=v0.1.0"
}
