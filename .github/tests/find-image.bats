#!/usr/bin/env bats
# The first layer: the step that looks for the image, with a fake docker command for every kind of answer of the registry.

setup() {
  load helpers
  prepare_step
  use_fake_docker
}

teardown() {
  check_fake_commands
}

refused_message="The registry refused three times to show the image of this commit; nothing is published."
silent_message="The registry did not answer whether the image of this commit exists; nothing is published."

@test "an image that exists is found with one question" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_success
  assert_equal "$(step_output)" "found=true"
  assert_equal "$(calls_of 'imagetools inspect')" 1
}

@test "the line not found for the address of this commit means that there is no image" {
  answer 1 1 "ERROR: $IMAGE:$GITHUB_SHA: not found" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_success
  assert_equal "$(step_output)" "found=false"
  assert_equal "$(calls_of 'imagetools inspect')" 1
}

@test "the line not found is recognised in other letters" {
  answer 1 1 "error: $IMAGE:$GITHUB_SHA: Not Found" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_success
  assert_equal "$(step_output)" "found=false"
}

@test "not found for the address of another commit is not taken for a missing image" {
  answer 1 1 "ERROR: $IMAGE:fedcba9876543210fedcba9876543210fedcba98: not found" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$silent_message"
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of 'imagetools inspect')" 3
}

@test "not found about the platform is not taken for a missing image" {
  answer 1 1 "ERROR: no match for platform in manifest $DIGEST_A: not found" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$silent_message"
  assert_equal "$(step_output)" ""
}

@test "a missing program is not taken for a missing image" {
  answer 1 127 "sh: 1: docker-buildx: not found" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$silent_message"
  assert_equal "$(step_output)" ""
}

@test "manifest unknown is not taken for a missing image" {
  answer 1 1 "ERROR: manifest unknown" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$silent_message"
  assert_equal "$(step_output)" ""
}

@test "name unknown is not taken for a missing image" {
  answer 1 1 "ERROR: name unknown: repository name not known to registry" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$silent_message"
  assert_equal "$(step_output)" ""
}

@test "a refusal 401 three times fails the step without an answer" {
  answer 1 1 "$(status_error '401 Unauthorized')" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$refused_message"
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of 'imagetools inspect')" 3
}

@test "a refusal 403 three times fails the step without an answer" {
  answer 1 1 "$(status_error '403 Forbidden')"$'\n'"denied" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$refused_message"
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of 'imagetools inspect')" 3
}

@test "too many requests 429 three times fails the step without an answer" {
  answer 1 1 "$(status_error '429 Too Many Requests')" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$silent_message"
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of 'imagetools inspect')" 3
}

@test "a failure 503 three times fails the step without an answer" {
  answer 1 1 "$(status_error '503 Service Unavailable')" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$silent_message"
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of 'imagetools inspect')" 3
}

@test "an error without a message is not taken for a missing image" {
  answer 1 1 "" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$silent_message"
  assert_equal "$(step_output)" ""
}

@test "after a failure 503 the second answer not found is taken" {
  answer 1 1 "$(status_error '503 Service Unavailable')" "$IMAGE:$GITHUB_SHA"
  answer 2 1 "ERROR: $IMAGE:$GITHUB_SHA: not found" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_success
  assert_equal "$(step_output)" "found=false"
  assert_equal "$(calls_of 'imagetools inspect')" 2
}

@test "after too many requests 429 the second answer that the image exists is taken" {
  answer 1 1 "$(status_error '429 Too Many Requests')" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_success
  assert_equal "$(step_output)" "found=true"
  assert_equal "$(calls_of 'imagetools inspect')" 2
}

@test "the pause between the questions is 30 seconds, twice" {
  answer 1 1 "$(status_error '503 Service Unavailable')" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_equal "$(cat "$FAKE_DOCKER/sleeps")" $'30\n30'
}

@test "a command that fails without a word is named, and it is no answer about the image" {
  answer 1 1 "$(status_error '503 Service Unavailable')" "$IMAGE:$GITHUB_SHA"
  run_failing sleep 1 '*' "$FIND_IMAGE"
  assert_failure 43
  assert_output --partial "A command of find-image.sh failed, in the line "
  assert_equal "$(step_output)" ""
}

@test "the registry is asked exactly three times when it keeps failing" {
  answer 1 1 "$(status_error '502 Bad Gateway')" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_equal "$(calls_of 'imagetools inspect')" 3
}

@test "a refusal mixed with other failures is reported as no answer" {
  answer 1 1 "$(status_error '401 Unauthorized')" "$IMAGE:$GITHUB_SHA"
  answer 2 1 "$(status_error '503 Service Unavailable')" "$IMAGE:$GITHUB_SHA"
  answer 3 1 "$(status_error '401 Unauthorized')" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert_output --partial "$silent_message"
  refute_output --partial "$refused_message"
}

@test "the version of docker buildx is in the log before the first question" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_success
  assert_line --index 0 "github.com/docker/buildx v0.0.0-fake 0000000"
  assert_equal "$(head -n 1 "$FAKE_DOCKER/calls")" "buildx version"
}

@test "an unclear answer writes nothing to the step output" {
  answer 1 1 "$(status_error '500 Internal Server Error')" "$IMAGE:$GITHUB_SHA"
  run bash "$FIND_IMAGE"
  assert_failure
  assert [ ! -s "$GITHUB_OUTPUT" ]
}
