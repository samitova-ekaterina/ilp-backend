#!/usr/bin/env bats
# The first layer: the step that sets the tag develop, with fake docker and git commands and different orders of commits.

setup() {
  load helpers
  prepare_step
  use_fake_docker
  use_fake_git
}

teardown() {
  check_fake_commands
}

NEWER=1111111111111111111111111111111111111111
OLDER=2222222222222222222222222222222222222222

@test "the tag develop is set on the image of the newest commit of develop, by its checksum" {
  develop_history "$GITHUB_SHA" "$OLDER"
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 3 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  answer 4 0 "$(description "$DIGEST_A" "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_success
  assert_equal "$(git_calls '^fetch --quiet --no-tags --depth=30 origin develop$')" 1
  assert_equal "$(git_calls '^rev-list --first-parent --max-count=30 FETCH_HEAD$')" 1
  assert_equal "$(calls_of "^buildx imagetools create --prefer-index=false --tag $IMAGE:develop $IMAGE@$DIGEST_A\$")" 1
  assert_equal "$(calls_of 'imagetools create')" 1
  assert_equal "$(calls_of 'imagetools inspect')" 4
  assert_equal "$(step_output)" $'attempt='"$GITHUB_SHA"$'\ndevelop=moved\ncommit='"$GITHUB_SHA"$'\naddress='"$IMAGE@$DIGEST_A"
}

@test "a newer commit without an image, whose checks are red, does not keep the tag on an older image" {
  develop_history "$NEWER" "$GITHUB_SHA" "$OLDER"
  answer 1 1 "$(missing "$IMAGE:$NEWER")" "$IMAGE:$NEWER"
  answer 2 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 3 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 4 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  answer 5 0 "$(description "$DIGEST_A" "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_success
  assert_equal "$(calls_of "^buildx imagetools create --prefer-index=false --tag $IMAGE:develop $IMAGE@$DIGEST_A\$")" 1
  assert_equal "$(step_output)" $'attempt='"$GITHUB_SHA"$'\ndevelop=moved\ncommit='"$GITHUB_SHA"$'\naddress='"$IMAGE@$DIGEST_A"
}

@test "a run of an older commit that ends late sets the tag on the newest commit with an image, not on its own" {
  develop_history "$NEWER" "$GITHUB_SHA"
  answer 1 0 "$(description "$DIGEST_B" "$IMAGE:$NEWER")" "$IMAGE:$NEWER"
  answer 2 0 "$(description "$DIGEST_B" "$IMAGE:$NEWER")" "$IMAGE:$NEWER"
  answer 3 0 "$(description "$DIGEST_A" "$IMAGE:develop")" "$IMAGE:develop"
  answer 4 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_success
  assert_output --partial "The tag follows the newest commit of develop with an image, not the commit of this run, $GITHUB_SHA."
  assert_equal "$(calls_of "^buildx imagetools create --prefer-index=false --tag $IMAGE:develop $IMAGE@$DIGEST_B\$")" 1
  assert_equal "$(calls_of 'imagetools create')" 1
  assert_equal "$(step_output)" $'attempt='"$NEWER"$'\ndevelop=moved\ncommit='"$NEWER"$'\naddress='"$IMAGE@$DIGEST_B"
}

@test "a tag that already names the image of the newest commit is not written again" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 3 0 "$(description "$DIGEST_A" "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_success
  assert_output --partial "The tag develop already names the image of $GITHUB_SHA; nothing is written."
  assert_equal "$(calls_of 'imagetools create')" 0
  assert_equal "$(step_output)" $'develop=kept\ncommit='"$GITHUB_SHA"$'\naddress='"$IMAGE@$DIGEST_A"
}

@test "the first time, when there is no tag develop yet, the tag is created" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 3 1 "$(missing "$IMAGE:develop")" "$IMAGE:develop"
  answer 4 0 "$(description "$DIGEST_A" "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_success
  assert_equal "$(calls_of "^buildx imagetools create --prefer-index=false --tag $IMAGE:develop $IMAGE@$DIGEST_A\$")" 1
  assert_equal "$(step_output)" $'attempt='"$GITHUB_SHA"$'\ndevelop=moved\ncommit='"$GITHUB_SHA"$'\naddress='"$IMAGE@$DIGEST_A"
}

@test "a refusal of the registry on the way is not taken for a commit without an image and leaves the tag" {
  develop_history "$NEWER" "$GITHUB_SHA"
  answer 1 1 "$(status_error '401 Unauthorized')" "$IMAGE:$NEWER"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The registry gave no clear answer about the image of $NEWER; the tag develop is not moved."
  assert_equal "$(calls_of 'imagetools inspect')" 3
  assert_equal "$(calls_of 'imagetools create')" 0
  assert_equal "$(step_output)" ""
}

@test "an unclear answer about the tag develop stops the step without moving the tag" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 3 1 "$(status_error '503 Service Unavailable')" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The registry did not say where the tag develop stands; the tag is not moved."
  assert_equal "$(calls_of 'imagetools create')" 0
  assert_equal "$(step_output)" ""
}

@test "no image among the newest commits of develop fails the step" {
  develop_history "$NEWER" "$GITHUB_SHA" "$OLDER"
  answer 1 1 "$(missing "$IMAGE:$NEWER")" "$IMAGE:$NEWER"
  answer 2 1 "$(missing "$IMAGE:$GITHUB_SHA")" "$IMAGE:$GITHUB_SHA"
  answer 3 1 "$(missing "$IMAGE:$OLDER")" "$IMAGE:$OLDER"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "None of the 3 newest commits of develop has an image in the registry; the tag develop is not moved."
  assert_equal "$(calls_of 'imagetools inspect')" 3
  assert_equal "$(calls_of 'imagetools create')" 0
  assert_equal "$(step_output)" ""
}

@test "a tag develop that names another checksum after the write fails the step" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 3 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  answer 4 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The tag develop does not name the image of $GITHUB_SHA after the write"
  assert_equal "$(step_output)" "attempt=$GITHUB_SHA"
}

@test "a checksum of the image that is not read fails the step without moving the tag" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 $'Name:      '"$IMAGE:$GITHUB_SHA"$'\nMediaType: application/vnd.oci.image.manifest.v1+json' "$IMAGE:$GITHUB_SHA"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The checksum of the image of $GITHUB_SHA was not read"
  assert_equal "$(calls_of 'imagetools create')" 0
  assert_equal "$(step_output)" ""
}

@test "a line of the history that is not a commit stops the step before any question to the registry" {
  develop_history "fatal: bad revision"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "gave a line that is not a commit"
  assert_equal "$(calls_of 'imagetools')" 0
  assert_equal "$(step_output)" ""
}

@test "a failed fetch of develop stops the step before any question to the registry" {
  echo 128 > "$FAKE_DOCKER/git-fetch.code"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_equal "$(git_calls '^rev-list ')" 0
  assert_equal "$(calls_of 'imagetools')" 0
  assert_equal "$(step_output)" ""
}

@test "a failed read of the tag after the write says that the move is not known and marks the start of the write" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 3 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  answer 4 1 "$(status_error '503 Service Unavailable')" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The tag develop was written, but the registry did not show it afterwards; whether it names the image of $GITHUB_SHA is not known."
  refute_output --partial "does not name the image"
  assert_equal "$(calls_of 'imagetools create')" 1
  assert_equal "$(step_output)" "attempt=$GITHUB_SHA"
}

@test "a failed write of the tag says that the move is not known and marks the start of the write" {
  echo 1 > "$FAKE_DOCKER/create.code"
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 3 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The write of the tag develop failed; whether it names the image of $GITHUB_SHA is not known."
  assert_equal "$(calls_of 'imagetools inspect')" 3
  assert_equal "$(step_output)" "attempt=$GITHUB_SHA"
}

@test "an answer about the tag develop without a checksum stops the step before the write" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 3 0 "$(no_checksum "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The registry did not say where the tag develop stands; the tag is not moved."
  assert_equal "$(calls_of 'imagetools create')" 0
  assert_equal "$(step_output)" ""
}

@test "an answer without a checksum after the write says that the move is not known" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 3 0 "$(description "$DIGEST_B" "$IMAGE:develop")" "$IMAGE:develop"
  answer 4 0 "$(no_checksum "$IMAGE:develop")" "$IMAGE:develop"
  run bash "$MOVE_DEVELOP_TAG"
  assert_failure
  assert_output --partial "The tag develop was written, but the registry showed it without a checksum afterwards; whether it names the image of $GITHUB_SHA is not known."
  refute_output --partial "does not name"
  assert_equal "$(step_output)" "attempt=$GITHUB_SHA"
}
