#!/usr/bin/env bash
# Takes official images before a job needs them: from Docker Hub first and, when it refuses, from Amazon ECR Public, where Docker
# publishes the same images. Docker Hub counts the downloads by the address of the machine, and the machines of GitHub are shared.
# Usage: pull-images.sh <name:tag>... Tested by the job Pipeline steps: .github/tests/pull-images.bats.
set -eu
# A command can fail without a word; its text goes to the log as it stands here, without the values.
trap 'echo "A command of pull-images.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR

second=public.ecr.aws/docker/library
# The names are read from the files that use the images; an empty list means that they were not found there.
if [[ $# -eq 0 ]]; then
  echo "No image is named: the names were not found in the file that uses them."
  exit 1
fi
for image in "$@"; do
  # Only official images have a one-word name, and only they are in the second registry.
  if [[ ! "$image" =~ ^[a-z0-9]+([._-][a-z0-9]+)*:[A-Za-z0-9_][A-Za-z0-9._-]*$ ]]; then
    echo "'$image' is not an official image with a tag; nothing is taken for it."
    exit 1
  fi
done
for image in "$@"; do
  if docker pull --quiet "$image"; then
    echo "$image is taken from Docker Hub."
    continue
  fi
  echo "Docker Hub did not give $image; $second is asked for it."
  if ! docker pull --quiet "$second/$image"; then
    echo "Neither Docker Hub nor $second gave $image."
    exit 1
  fi
  # Under its usual name the image is found by the tests and by the build.
  docker tag "$second/$image" "$image"
  echo "$image is taken from $second."
done
