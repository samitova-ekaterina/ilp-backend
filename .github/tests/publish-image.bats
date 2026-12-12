#!/usr/bin/env bats
# The first layer: the step that publishes the image, with fake docker and git commands; the answer of the lookup comes as FOUND.

setup() {
  load helpers
  prepare_step
  use_fake_docker
  use_fake_git
}

OLDER=fedcba9876543210fedcba9876543210fedcba98

@test "an image that is already published is kept and its address is read from the registry" {
  answer 1 0 "$(description "$DIGEST_A")"
  run env FOUND=true bash "$PUBLISH_IMAGE"
  assert_success
  run step_output
  assert_line "again=true"
  assert_line "address=$IMAGE@$DIGEST_A"
  assert_equal "$(calls_of '^push ')" 0
  assert_equal "$(calls_of '^load ')" 0
}

@test "a missing image is pushed once and its address is read from the registry" {
  answer 1 0 "$(description "$DIGEST_A")"
  run env FOUND=false bash "$PUBLISH_IMAGE"
  assert_success
  run step_output
  assert_line "address=$IMAGE@$DIGEST_A"
  refute_line "again=true"
  assert_equal "$(calls_of '^load --input image.tar$')" 1
  assert_equal "$(calls_of "^push $IMAGE:$GITHUB_SHA\$")" 1
  assert_equal "$(calls_of '^push ')" 1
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
  answer 1 0 "$(description "$DIGEST_A")"
  answer 2 0 "$(description "$DIGEST_A")"
  run env FOUND=true GITHUB_REF_TYPE=tag GITHUB_REF_NAME=v0.1.0 bash "$PUBLISH_IMAGE"
  assert_success
  assert_equal "$(calls_of "^buildx imagetools create --prefer-index=false --tag $IMAGE:v0.1.0 $IMAGE@$DIGEST_A\$")" 1
  assert_equal "$(calls_of '^push ')" 0
  assert_equal "$(calls_of '^load ')" 0
  assert_equal "$(step_output)" $'again=true\naddress='"$IMAGE@$DIGEST_A"
}

@test "a version that names another checksum fails the step" {
  answer 1 0 "$(description "$DIGEST_A")"
  answer 2 0 "$(description "$DIGEST_B")"
  run env FOUND=true GITHUB_REF_TYPE=tag GITHUB_REF_NAME=v0.1.0 bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "The version v0.1.0 does not name the image of the commit"
  run step_output
  refute_output --partial "address="
}

@test "a checksum that is not read fails the step without an address" {
  answer 1 0 $'Name:      '"$IMAGE:$GITHUB_SHA"$'\nMediaType: application/vnd.oci.image.manifest.v1+json'
  run env FOUND=true bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "The checksum of the image was not read"
  run step_output
  refute_output --partial "address="
  assert_equal "$(calls_of 'imagetools create')" 0
}

@test "a failed push fails the step without an address" {
  echo 1 > "$FAKE_DOCKER/push.code"
  answer 1 0 "$(description "$DIGEST_A")"
  run env FOUND=false bash "$PUBLISH_IMAGE"
  assert_failure
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of 'imagetools inspect')" 0
  assert_equal "$(calls_of 'imagetools create')" 0
}

@test "no answer of the lookup is not taken for a missing image" {
  answer 1 0 "$(description "$DIGEST_A")"
  run env FOUND= bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "The step that looks for the image gave no answer; nothing is published."
  assert_equal "$(calls_of '^push ')" 0
  assert_equal "$(calls_of '^load ')" 0
  assert_equal "$(step_output)" ""
}

@test "the tag develop is set on the new image of the newest commit of develop, by its checksum" {
  answer 1 0 "$(description "$DIGEST_A")"
  answer 2 0 "$(description "$DIGEST_A")"
  run env FOUND=false bash "$PUBLISH_IMAGE"
  assert_success
  assert_equal "$(git_calls '^ls-remote origin refs/heads/develop$')" 1
  assert_equal "$(calls_of "^buildx imagetools create --prefer-index=false --tag $IMAGE:develop $IMAGE@$DIGEST_A\$")" 1
  assert_equal "$(calls_of 'imagetools create')" 1
  assert_equal "$(calls_of '^push ')" 1
  assert_equal "$(calls_of "^buildx imagetools inspect $IMAGE:develop\$")" 1
  assert_equal "$(step_output)" $'develop=moved\naddress='"$IMAGE@$DIGEST_A"
}

@test "a rerun of the newest commit sets the tag develop on the same image again, without a push" {
  answer 1 0 "$(description "$DIGEST_A")"
  answer 2 0 "$(description "$DIGEST_A")"
  run env FOUND=true bash "$PUBLISH_IMAGE"
  assert_success
  assert_equal "$(calls_of "^buildx imagetools create --prefer-index=false --tag $IMAGE:develop $IMAGE@$DIGEST_A\$")" 1
  assert_equal "$(calls_of '^push ')" 0
  assert_equal "$(step_output)" $'again=true\ndevelop=moved\naddress='"$IMAGE@$DIGEST_A"
}

@test "a rerun of an older commit does not move the tag develop back" {
  echo "$OLDER" > "$FAKE_DOCKER/git-head"
  answer 1 0 "$(description "$DIGEST_A")"
  run env FOUND=true bash "$PUBLISH_IMAGE"
  assert_success
  assert_output --partial "The branch develop has a newer commit, $OLDER; the tag develop is not moved."
  assert_equal "$(calls_of 'imagetools create')" 0
  assert_equal "$(step_output)" $'again=true\ndevelop=kept\naddress='"$IMAGE@$DIGEST_A"
}

@test "a version does not touch the tag develop" {
  answer 1 0 "$(description "$DIGEST_A")"
  answer 2 0 "$(description "$DIGEST_A")"
  run env FOUND=true GITHUB_REF_TYPE=tag GITHUB_REF_NAME=v0.1.0 bash "$PUBLISH_IMAGE"
  assert_success
  assert_equal "$(calls_of ":develop ")" 0
  assert_equal "$(git_calls 'ls-remote')" 0
  run step_output
  refute_output --partial "develop="
}

@test "the tag develop that names another checksum fails the step without an address" {
  answer 1 0 "$(description "$DIGEST_A")"
  answer 2 0 "$(description "$DIGEST_B")"
  run env FOUND=false bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "The tag develop does not name the image of the commit"
  assert_equal "$(step_output)" ""
}

@test "the newest commit of develop that is not learned fails the step and leaves the tag develop" {
  echo 128 > "$FAKE_DOCKER/git.code"
  answer 1 0 "$(description "$DIGEST_A")"
  run env FOUND=true bash "$PUBLISH_IMAGE"
  assert_failure
  assert_output --partial "The newest commit of develop was not learned; the tag develop is not moved."
  assert_equal "$(calls_of 'imagetools create')" 0
  run step_output
  refute_output --partial "address="
  refute_output --partial "develop="
}
