#!/usr/bin/env bats
# The images from Docker Hub or from the second registry, with a fake docker command.

setup() {
  load helpers
  prepare_step
  use_fake_docker
  second=public.ecr.aws/docker/library
}

teardown() { check_fake_commands; }

# refuses <image>: the registry refuses this image.
refuses() { touch "$FAKE_DOCKER/refuses-$(tr '/:' '__' <<< "$1")"; }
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
  assert_equal "$(calls_of '^tag ')" 0
}

@test "the usual name is not given: the step fails" {
  refuses postgres:17.5
  echo 1 > "$FAKE_DOCKER/tag.code"
  run bash "$PULL_IMAGES" postgres:17.5
  assert_failure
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

@test "the steps of the workflow take the images that the tests and the Dockerfile name" {
  local root="$BATS_TEST_DIRNAME/../.." commands command
  mapfile -t commands < <(sed -n 's/^        run: \(.*xargs bash .github\/scripts\/pull-images.sh\)$/\1/p' "$root/.github/workflows/checks.yml")
  assert_equal "${#commands[@]}" 2
  cd "$root" || return 1
  for command in "${commands[@]}"; do
    run bash -e -c "$command"
    assert_success
  done
  assert_equal "$(all_calls | sort)" "$(grep -h -o -E 'eclipse-temurin:[^ ]+|postgres:[^"]+' Dockerfile src/test/java/io/github/samitovaekaterina/ilp/TestDatabase.java | sort -u | sed 's/^/pull --quiet /')"
}

@test "the step of the Dockerfile finds every form of FROM" {
  local command
  command=$(sed -n 's/^        run: \(.*Dockerfile.*xargs\) bash .github\/scripts\/pull-images.sh$/\1 echo/p' "$BATS_TEST_DIRNAME/../workflows/checks.yml")
  cd "$BATS_TEST_TMPDIR" || return 1
  printf 'FROM a:1 AS x\nfrom b:2\n  FROM\tc:3\nCOPY --from=x /a /a\n# FROM d:4\n' > Dockerfile
  run bash -e -c "$command"
  assert_output "a:1 b:2 c:3"
}

@test "Ryuk is off in the step that runs the tests with a real PostgreSQL" {
  local step
  step=$(sed -n '/- name: Run the tests with a real PostgreSQL/,/^        run:/p' "$BATS_TEST_DIRNAME/../workflows/checks.yml")
  assert_regex "$step" "TESTCONTAINERS_RYUK_DISABLED: 'true'"
}
