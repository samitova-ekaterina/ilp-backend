#!/usr/bin/env bats
# The images from Docker Hub or from the second registry, with a fake docker command.

setup() {
  load helpers
  prepare_step
  use_fake_docker
  second=public.ecr.aws/docker/library
}

teardown() { check_fake_commands; }

all_calls() { cat "$FAKE_DOCKER/calls"; }

@test "Docker Hub gives the image: the second registry is not asked" {
  run bash "$PULL_IMAGES" postgres:17.5
  assert_success
  assert_line "postgres:17.5 is taken from Docker Hub."
  assert_equal "$(all_calls)" "pull --quiet postgres:17.5"
}

@test "Docker Hub refuses: the image comes from the second registry under its usual name" {
  refuses postgres:17.5
  run bash "$PULL_IMAGES" postgres:17.5
  assert_success
  assert_line "postgres:17.5 is taken from $second."
  assert_equal "$(all_calls)" "pull --quiet postgres:17.5
pull --quiet $second/postgres:17.5
tag $second/postgres:17.5 postgres:17.5"
}

@test "both registries refuse: the step fails and names them" {
  refuses postgres:17.5
  refuses "$second/postgres:17.5"
  run bash "$PULL_IMAGES" postgres:17.5
  assert_failure
  assert_line "Neither Docker Hub nor $second gave postgres:17.5."
  refute_output --partial "is taken from"
  assert_equal "$(calls_of '^tag ')" 0
}

@test "the usual name is not given: the step fails" {
  refuses postgres:17.5
  echo 1 > "$FAKE_DOCKER/tag.code"
  run bash "$PULL_IMAGES" postgres:17.5
  assert_failure
  refute_output --partial "is taken from"
}

@test "a command that fails without a word is named, and the image does not count as taken" {
  refuses postgres:17.5
  run_failing docker 1 'tag*' "$PULL_IMAGES" postgres:17.5
  assert_named pull-images.sh
  refute_output --partial "is taken from"
}

@test "every image is taken, each from the registry that gives it" {
  refuses eclipse-temurin:25-jre
  run bash "$PULL_IMAGES" eclipse-temurin:25-jre postgres:17.5
  assert_success
  assert_line "eclipse-temurin:25-jre is taken from $second."
  assert_line "postgres:17.5 is taken from Docker Hub."
}

@test "no image is named: the step fails without a question" {
  run bash "$PULL_IMAGES"
  assert_failure
  assert_equal "$(all_calls)" ""
}

@test "an image that is not official stops the step before the first download" {
  for name in testcontainers/ryuk:0.12.0 layers ghcr.io/owner/image:1 'postgres:17.5;ls'; do
    run bash "$PULL_IMAGES" postgres:17.5 "$name"
    assert_failure
    assert_output "'$name' is not an official image with a tag; nothing is taken for it."
  done
  assert_equal "$(all_calls)" ""
}

@test "the first image from Docker Hub does not stop the others" {
  refuses postgres:17.5
  run bash "$PULL_IMAGES" eclipse-temurin:25-jre postgres:17.5
  assert_success
  assert_line "eclipse-temurin:25-jre is taken from Docker Hub."
  assert_line "postgres:17.5 is taken from $second."
}
