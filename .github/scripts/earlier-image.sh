#!/usr/bin/env bash
# Finds the image of the version that the owner names for a return, a commit of develop or a version tag like v0.1.0, and writes the
# commit and the address with the checksum for deploy.sh. A return changes the server only: the database keeps every migration that
# newer versions have applied, so the script names those that this version does not know and stops unless the owner has agreed to them.
# Tested by the job Pipeline steps: .github/tests/earlier-image.bats.
set -eu
# shellcheck source-path=SCRIPTDIR source=registry.sh
source "$(dirname "$0")/registry.sh"

# VERSION and KEEP_MIGRATIONS: the two fields of the form; GITHUB_SHA: the newest commit of develop at the start of the run, whose whole
# history is at hand.
version="${VERSION:-}"
migrations=src/main/resources/db/changelog/migrations

# A run that is started again keeps the commit and the agreement of its first start, and neither knows the migrations that came since.
if [[ "${GITHUB_RUN_ATTEMPT:-}" != 1 ]]; then
  echo "A return is not repeated with the button Re-run: start the action anew and fill in its form. Nothing is deployed."
  exit 1
fi

if [[ "$version" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  if ! commit=$(git rev-parse --quiet --verify "refs/tags/$version^{commit}"); then
    echo "There is no version $version; nothing is deployed."
    exit 1
  fi
elif [[ "$version" =~ ^[0-9a-f]{40}$ ]]; then
  commit="$version"
else
  echo "The version must be a commit of develop, all 40 characters, or a version tag like v0.1.0; nothing is deployed."
  exit 1
fi

# The commits of merged branches belong to the history too, but only a commit of develop itself can have an image.
history=$(git rev-list --first-parent "$GITHUB_SHA")
if ! grep -q -x -F -e "$commit" <<< "$history"; then
  echo "$commit is not a commit of develop itself; nothing is deployed."
  exit 1
fi

# Every migration that a later commit touched, also one that was taken away again: the database has applied it all the same.
newer=$(git log --first-parent --no-renames --format= --name-only "$commit..$GITHUB_SHA" -- "$migrations")
newer=$(sort --unique <<< "$newer")
count=0
if [[ -n "$newer" ]]; then count=$(wc -l <<< "$newer"); fi
echo "migrations=$count" >> "$GITHUB_OUTPUT"
if ((count > 0)); then
  echo "The database keeps migrations that the version $commit does not know, $count in all:"
  echo "$newer"
  if [[ "${KEEP_MIGRATIONS:-}" != true ]]; then
    echo "The version may not work with them; nothing is deployed. To deploy it all the same, start the action again and tick the second field."
    exit 1
  fi
fi

status=0
digest=$(digest_of "$IMAGE:$commit") || status=$?
if [[ "$status" -eq 2 ]]; then
  echo "There is no image of $commit: only a commit whose checks are all green and that changes more than .md files has one. Nothing is deployed."
  exit 1
elif [[ "$status" -ne 0 ]]; then
  echo "The registry gave no clear answer about the image of $commit; nothing is deployed."
  exit 1
fi
address="$IMAGE@$digest"
echo "The image to deploy: $address, of the commit $commit."
echo "commit=$commit" >> "$GITHUB_OUTPUT"
echo "address=$address" >> "$GITHUB_OUTPUT"
