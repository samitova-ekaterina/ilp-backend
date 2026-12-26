#!/usr/bin/env bats
# The first layer: the step that publishes the image, with fake docker and git commands; the answer of the lookup comes as FOUND.

setup() {
  load helpers
  prepare_step
  use_fake_docker
  use_fake_git
}

teardown() {
  check_fake_commands
}

@test "an image that is already published is kept and its address is read from the registry" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  run env FOUND=true bash "$PUBLISH_IMAGE"
  assert_success
  run step_output
  assert_line "again=true"
  assert_line "address=$IMAGE@$DIGEST_A"
  assert_equal "$(calls_of '^push ')" 0
  assert_equal "$(calls_of '^load ')" 0
}

@test "a missing image is pushed once and its address is read from the registry" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  run env FOUND=false bash "$PUBLISH_IMAGE"
  assert_success
  run step_output
  assert_line "address=$IMAGE@$DIGEST_A"
  refute_line "again=true"
  assert_equal "$(calls_of '^load --input image.tar$')" 1
  assert_equal "$(calls_of "^push $IMAGE:$GITHUB_SHA\$")" 1
  assert_equal "$(calls_of '^push ')" 1
}

@test "a command that fails without a word before the push is named, and nothing is pushed" {
  FOUND=false run_failing docker 1 'load*' "$PUBLISH_IMAGE"
  assert_named publish-image.sh
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of '^push ')" 0
}

@test "a version on a commit without a published image fails without a push" {
  run env FOUND=false GITHUB_REF_TYPE=tag GITHUB_REF_NAME=v0.1.0 bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "a version is set only on a commit of develop whose image is published"
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of '^push ')" 0
  assert_equal "$(calls_of '^load ')" 0
  assert_equal "$(calls_of 'imagetools create')" 0
}

@test "a version is added to the published image by its checksum, without a new build" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_A" "$IMAGE:v0.1.0")" "$IMAGE:v0.1.0"
  run env FOUND=true GITHUB_REF_TYPE=tag GITHUB_REF_NAME=v0.1.0 bash "$PUBLISH_IMAGE"
  assert_success
  assert_equal "$(calls_of "^buildx imagetools create --prefer-index=false --tag $IMAGE:v0.1.0 $IMAGE@$DIGEST_A\$")" 1
  assert_equal "$(calls_of '^push ')" 0
  assert_equal "$(calls_of '^load ')" 0
  assert_equal "$(step_output)" $'again=true\nattempt=v0.1.0\naddress='"$IMAGE@$DIGEST_A"
}

@test "a version that names another checksum fails the step" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_B" "$IMAGE:v0.1.0")" "$IMAGE:v0.1.0"
  run env FOUND=true GITHUB_REF_TYPE=tag GITHUB_REF_NAME=v0.1.0 bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "The version v0.1.0 does not name the image of the commit"
  run step_output
  refute_output --partial "address="
}

@test "a checksum that is not read fails the step without an address" {
  answer 1 0 $'Name:      '"$IMAGE:$GITHUB_SHA"$'\nMediaType: application/vnd.oci.image.manifest.v1+json' "$IMAGE:$GITHUB_SHA"
  run env FOUND=true bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "The checksum of the image was not read"
  run step_output
  refute_output --partial "address="
  assert_equal "$(calls_of 'imagetools create')" 0
}

@test "a failed push fails the step without an address" {
  echo 1 > "$FAKE_DOCKER/push.code"
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  run env FOUND=false bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "The push of the image of this commit failed; whether the registry has it is not known."
  assert_equal "$(step_output)" "attempt=$GITHUB_SHA"
  assert_equal "$(calls_of 'imagetools inspect')" 0
  assert_equal "$(calls_of 'imagetools create')" 0
}

@test "no answer of the lookup is not taken for a missing image" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  run env FOUND= bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "The step that looks for the image gave no answer; nothing is published."
  assert_equal "$(calls_of '^push ')" 0
  assert_equal "$(calls_of '^load ')" 0
  assert_equal "$(step_output)" ""
}

@test "a version does not touch the tag develop" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_A" "$IMAGE:v0.1.0")" "$IMAGE:v0.1.0"
  run env FOUND=true GITHUB_REF_TYPE=tag GITHUB_REF_NAME=v0.1.0 bash "$PUBLISH_IMAGE"
  assert_success
  assert_equal "$(calls_of ":develop ")" 0
  assert_equal "$(cat "$FAKE_DOCKER/git-calls")" ""
  run step_output
  refute_output --partial "develop="
}

@test "the image of a commit of develop is published without touching the tag develop" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  run env FOUND=false bash "$PUBLISH_IMAGE"
  assert_success
  assert_equal "$(calls_of ':develop')" 0
  assert_equal "$(calls_of 'imagetools create')" 0
  assert_equal "$(cat "$FAKE_DOCKER/git-calls")" ""
  assert_equal "$(step_output)" $'attempt='"$GITHUB_SHA"$'\naddress='"$IMAGE@$DIGEST_A"
}

@test "a checksum that is not read after a push fails the step and keeps the mark of the push" {
  answer 1 1 "$(status_error '503 Service Unavailable')" "$IMAGE:$GITHUB_SHA"
  run env FOUND=false bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "The checksum of the image was not read; no address is given."
  assert_equal "$(calls_of "^push $IMAGE:$GITHUB_SHA\$")" 1
  assert_equal "$(step_output)" "attempt=$GITHUB_SHA"
}

@test "a failed write of the version says that it is not known whether the version names the image" {
  echo 1 > "$FAKE_DOCKER/create.code"
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  run env FOUND=true GITHUB_REF_TYPE=tag GITHUB_REF_NAME=v0.1.0 bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "The write of the version v0.1.0 failed; whether it names the image of the commit is not known."
  assert_equal "$(calls_of 'imagetools inspect')" 1
  assert_equal "$(step_output)" $'again=true\nattempt=v0.1.0'
}

@test "a failed read of the version after the write says that it is not known whether the version names the image" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 1 "$(status_error '503 Service Unavailable')" "$IMAGE:v0.1.0"
  run env FOUND=true GITHUB_REF_TYPE=tag GITHUB_REF_NAME=v0.1.0 bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "The version v0.1.0 was written, but the registry did not show it afterwards; whether it names the image of the commit is not known."
  refute_output --partial "does not name"
  assert_equal "$(step_output)" $'again=true\nattempt=v0.1.0'
}

@test "a version shown without a checksum after the write is not taken for another image" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(no_checksum "$IMAGE:v0.1.0")" "$IMAGE:v0.1.0"
  run env FOUND=true GITHUB_REF_TYPE=tag GITHUB_REF_NAME=v0.1.0 bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "The version v0.1.0 was written, but the registry showed it without a checksum afterwards; whether it names the image of the commit is not known."
  refute_output --partial "does not name"
  assert_equal "$(step_output)" $'again=true\nattempt=v0.1.0'
}
