#!/usr/bin/env bats
# The first layer: the step that chooses the image to deploy, with fake docker and git commands and different orders of commits.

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

@test "the image of the newest commit of develop is chosen, by its checksum" {
  develop_history "$GITHUB_SHA" "$OLDER"
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  run bash "$CHOOSE_IMAGE"
  assert_success
  assert_equal "$(git_calls '^fetch --quiet --no-tags --depth=30 origin refs/heads/develop$')" 1
  assert_equal "$(git_calls '^rev-list --first-parent --max-count=30 FETCH_HEAD$')" 1
  assert_equal "$(calls_of 'imagetools inspect')" 2
  assert_equal "$(calls_of 'imagetools create')" 0
  assert_equal "$(step_output)" $'commit='"$GITHUB_SHA"$'\naddress='"$IMAGE@$DIGEST_A"
}

@test "a newer commit without an image, whose checks are red, does not leave the choice on an older image" {
  develop_history "$NEWER" "$GITHUB_SHA" "$OLDER"
  answer 1 1 "$(missing "$IMAGE:$NEWER")" "$IMAGE:$NEWER"
  answer 2 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 3 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  run bash "$CHOOSE_IMAGE"
  assert_success
  assert_equal "$(step_output)" $'commit='"$GITHUB_SHA"$'\naddress='"$IMAGE@$DIGEST_A"
}

@test "a run of an older commit that ends late chooses the newest commit with an image, not its own" {
  develop_history "$NEWER" "$GITHUB_SHA"
  answer 1 0 "$(description "$DIGEST_B" "$IMAGE:$NEWER")" "$IMAGE:$NEWER"
  answer 2 0 "$(description "$DIGEST_B" "$IMAGE:$NEWER")" "$IMAGE:$NEWER"
  run bash "$CHOOSE_IMAGE"
  assert_success
  assert_output --partial "The newest commit of develop with an image is $NEWER, not the commit of this run, $GITHUB_SHA."
  assert_equal "$(step_output)" $'commit='"$NEWER"$'\naddress='"$IMAGE@$DIGEST_B"
}

@test "a refusal of the registry on the way is not taken for a commit without an image" {
  develop_history "$NEWER" "$GITHUB_SHA"
  answer 1 1 "$(status_error '401 Unauthorized')" "$IMAGE:$NEWER"
  run bash "$CHOOSE_IMAGE"
  assert_failure
  assert_output --partial "The registry gave no clear answer about the image of $NEWER; nothing is deployed."
  assert_equal "$(calls_of 'imagetools inspect')" 3
  assert_equal "$(step_output)" ""
}

@test "an answer of the lookup that cannot be read, or that is neither yes nor no, does not let an older image take the place of the newest one" {
  local said scripts="$BATS_TEST_TMPDIR/scripts"
  develop_history "$GITHUB_SHA" "$OLDER"
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  run_failing cat 1 '*/lookup-1' "$CHOOSE_IMAGE"
  assert_named choose-image.sh
  assert_equal "$(step_output)" ""
  # The choice takes the lookup that lies next to it: here one that writes what the test wants.
  mkdir "$scripts"
  cp "$CHOOSE_IMAGE" "$scripts/choose-image.sh"
  cp "$REGISTRY" "$scripts/registry.sh"
  # shellcheck disable=SC2016 # the line of the lookup keeps its $ signs
  echo 'printf %s "$SAID" > "$GITHUB_OUTPUT"' > "$scripts/find-image.sh"
  for said in '' found= found=yes found=TRUE $'found=false\nfound=true'; do
    SAID="$said" run bash "$scripts/choose-image.sh"
    assert_failure 1
    assert_output "The lookup did not say whether the image of $GITHUB_SHA exists: '$said'; nothing is deployed."
    assert_equal "$(step_output)" ""
  done
  assert_equal "$(calls_of 'imagetools inspect')" 1
}

@test "no image among the newest commits of develop fails the step" {
  develop_history "$NEWER" "$GITHUB_SHA" "$OLDER"
  answer 1 1 "$(missing "$IMAGE:$NEWER")" "$IMAGE:$NEWER"
  answer 2 1 "$(missing "$IMAGE:$GITHUB_SHA")" "$IMAGE:$GITHUB_SHA"
  answer 3 1 "$(missing "$IMAGE:$OLDER")" "$IMAGE:$OLDER"
  run bash "$CHOOSE_IMAGE"
  assert_failure
  assert_output --partial "None of the 3 newest commits of develop has an image in the registry; nothing is deployed."
  assert_equal "$(calls_of 'imagetools inspect')" 3
  assert_equal "$(step_output)" ""
}

@test "a checksum of the image that is not read fails the step" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  answer 2 0 "$(no_checksum "$IMAGE:$GITHUB_SHA")" "$IMAGE:$GITHUB_SHA"
  run bash "$CHOOSE_IMAGE"
  assert_failure
  assert_output --partial "The checksum of the image of $GITHUB_SHA was not read; nothing is deployed."
  assert_equal "$(step_output)" ""
}

@test "a line of the history that is not a commit stops the step before any question to the registry" {
  develop_history "fatal: bad revision"
  run bash "$CHOOSE_IMAGE"
  assert_failure
  assert_output --partial "gave a line that is not a commit"
  assert_equal "$(calls_of 'imagetools')" 0
  assert_equal "$(step_output)" ""
}

@test "a failed fetch of develop stops the step before any question to the registry" {
  echo 128 > "$FAKE_DOCKER/git-fetch.code"
  run bash "$CHOOSE_IMAGE"
  assert_failure
  assert_equal "$(git_calls '^rev-list ')" 0
  assert_equal "$(calls_of 'imagetools')" 0
  assert_equal "$(step_output)" ""
}
