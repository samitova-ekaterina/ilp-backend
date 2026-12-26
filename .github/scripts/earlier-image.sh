#!/usr/bin/env bash
# Finds the image of the version that the owner names for a return, a commit of develop or a version tag like v0.1.0, and writes the
# commit and the address with the checksum for deploy.sh. A return changes the server only: the database keeps every migration that
# other versions have applied, so the script names the files of the migrations that this one may not know and stops unless the owner has
# agreed to them.
# Tested by the job Pipeline steps: .github/tests/earlier-image.bats.
set -euo pipefail
# A command can fail without a word; its text goes to the log as it stands here, without the values.
trap 'echo "A command of earlier-image.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR
# shellcheck source-path=SCRIPTDIR source=registry.sh
source "$(dirname "$0")/registry.sh"

# VERSION and KEEP_MIGRATIONS: the two fields of the form; GITHUB_SHA: the newest commit of develop when the form was sent, whose whole
# history is at hand.
version="${VERSION:-}"
# The first version. The images before it do not say which commit they are, or lack what the site of today asks the server for.
oldest=v0.1.0
# All that Liquibase reads: the list of the migrations and their files.
changelog=src/main/resources/db/changelog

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
if ! git merge-base --is-ancestor "refs/tags/$oldest" "$commit"; then
  echo "$commit is older than $oldest, the first version that a return can bring back; nothing is deployed."
  exit 1
fi

# A run can wait long for its turn, and one that is started again keeps its first commit. A version that was deployed in between may have
# brought migrations of which neither the list below nor the agreement in the form knows.
if ! git fetch --quiet --no-tags origin refs/heads/develop; then
  echo "GitHub did not say where develop stands now; nothing is deployed."
  exit 1
fi
tip=$(git rev-parse FETCH_HEAD)
if [[ "$tip" != "$GITHUB_SHA" ]]; then
  echo "develop has moved on since the form was sent; nothing is deployed. Start the action anew and fill in its form."
  exit 1
fi

# Every file of the migrations that a later commit touched, and every one that was taken away before: the database may have applied them all
# the same. The list that names the files counts too: a file can lie there first and join the list later.
newer=$(git log --first-parent --no-renames --format= --name-only "$commit..$GITHUB_SHA" -- "$changelog" ':(exclude)*.md')
before=$(git log --first-parent --no-renames --format= --name-only "$commit" -- "$changelog" ':(exclude)*.md' | sort --unique)
# Of all the files before, those that the version itself has are known to it. Nothing that can fail stands inside <( ): Bash passes over a failure
# there, and an empty list would mean that there is nothing to agree to.
known=$(git ls-tree -r --name-only "$commit" -- "$changelog" | sort)
gone=$(comm -23 <(echo "$before") <(echo "$known"))
unknown=$(printf '%s\n' "$newer" "$gone" | sed '/^$/d' | sort --unique)
count=0
if [[ -n "$unknown" ]]; then count=$(wc -l <<< "$unknown"); fi
echo "migrations=$count" >> "$GITHUB_OUTPUT"
if ((count > 0)); then
  echo "The database keeps what other versions have applied. Files of the migrations changed after $commit or taken away before it, $count in all:"
  echo "$unknown"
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
