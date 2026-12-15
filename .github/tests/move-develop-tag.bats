#!/usr/bin/env bats
# The first layer: the step that sets the tag develop on the deployed image, with a fake docker command.

setup() {
  load helpers
  prepare_step
  use_fake_docker
  export COMMIT="$GITHUB_SHA" ADDRESS="$IMAGE@$DIGEST_A"
}

teardown() {
  check_fake_commands
}

@test "the tag develop is set on the deployed image, by its checksum" {
  answer 1 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  answer 2 0 "$(description "$DIGEST_A" "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_success
  assert_equal "$(calls_of "^buildx imagetools create --prefer-index=false --tag $IMAGE:develop $IMAGE@$DIGEST_A\$")" 1
  assert_equal "$(calls_of 'imagetools create')" 1
  assert_equal "$(calls_of 'imagetools inspect')" 2
  assert_equal "$(step_output)" $'attempt='"$GITHUB_SHA"$'\ndevelop=moved'
}

@test "a tag that already names the deployed image is not written again" {
  answer 1 0 "$(description "$DIGEST_A" "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_success
  assert_output --partial "The tag develop already names the image of $GITHUB_SHA; nothing is written."
  assert_equal "$(calls_of 'imagetools create')" 0
  assert_equal "$(step_output)" "develop=kept"
}

@test "the first time, when there is no tag develop yet, the tag is created" {
  answer 1 1 "$(missing "$IMAGE:develop")" "$IMAGE:develop"
  answer 2 0 "$(description "$DIGEST_A" "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_success
  assert_equal "$(calls_of "^buildx imagetools create --prefer-index=false --tag $IMAGE:develop $IMAGE@$DIGEST_A\$")" 1
  assert_equal "$(step_output)" $'attempt='"$GITHUB_SHA"$'\ndevelop=moved'
}

@test "an unclear answer about the tag develop stops the step without moving the tag" {
  answer 1 1 "$(status_error '503 Service Unavailable')" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The registry did not say where the tag develop stands; the tag is not moved."
  assert_equal "$(calls_of 'imagetools create')" 0
  assert_equal "$(step_output)" ""
}

@test "an answer about the tag develop without a checksum stops the step before the write" {
  answer 1 0 "$(no_checksum "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The registry did not say where the tag develop stands; the tag is not moved."
  assert_equal "$(calls_of 'imagetools create')" 0
  assert_equal "$(step_output)" ""
}

@test "a tag develop that names another checksum after the write fails the step" {
  answer 1 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  answer 2 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The tag develop does not name the image of $GITHUB_SHA after the write"
  assert_equal "$(step_output)" "attempt=$GITHUB_SHA"
}

@test "a failed read of the tag after the write says that the move is not known and marks the start of the write" {
  answer 1 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  answer 2 1 "$(status_error '503 Service Unavailable')" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The tag develop was written, but the registry did not show it afterwards; whether it names the image of $GITHUB_SHA is not known."
  refute_output --partial "does not name the image"
  assert_equal "$(calls_of 'imagetools create')" 1
  assert_equal "$(step_output)" "attempt=$GITHUB_SHA"
}

@test "a failed write of the tag says that the move is not known and marks the start of the write" {
  echo 1 > "$FAKE_DOCKER/create.code"
  answer 1 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The write of the tag develop failed; whether it names the image of $GITHUB_SHA is not known."
  assert_equal "$(calls_of 'imagetools inspect')" 1
  assert_equal "$(step_output)" "attempt=$GITHUB_SHA"
}

@test "an answer without a checksum after the write says that the move is not known" {
  answer 1 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  answer 2 0 "$(no_checksum "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The tag develop was written, but the registry showed it without a checksum afterwards; whether it names the image of $GITHUB_SHA is not known."
  refute_output --partial "does not name"
  assert_equal "$(step_output)" "attempt=$GITHUB_SHA"
}

@test "no deployed image stops the step before any question to the registry" {
  export COMMIT=""
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The step got no deployed image; the tag develop is not moved."
  assert_equal "$(calls_of 'imagetools')" 0
  assert_equal "$(step_output)" ""
}

@test "an image of another place in the registry is not tagged" {
  export ADDRESS="ghcr.io/someone-else/ilp-backend@$DIGEST_A"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_equal "$(calls_of 'imagetools')" 0
  assert_equal "$(step_output)" ""
}
