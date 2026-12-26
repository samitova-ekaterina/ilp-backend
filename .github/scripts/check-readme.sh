#!/usr/bin/env bash
# Compares, word for word, what README says about Docker with a text whose commands were checked by hand: another command could act on the data of another project.
# The job Changed files runs it, because a change of .md files alone skips the tests of the job Pipeline steps. Tested there too: .github/tests/compose-file.bats.
# Arguments, for the tests: another README and another checked text.
set -euo pipefail
# A command can fail without a word; its text goes to the log as it stands here, without the values.
trap 'echo "A command of check-readme.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR

readme="${1:-README.md}"
checked="${2:-.github/tests/readme-docker.txt}"
work=$(mktemp -d)
trap 'rm -rf "$work" || true' EXIT

# The whole section about the set on a computer and, from the rest, every line that names Docker, Compose or a volume or hides a part of the text.
if ! tr -d '\r' < "$readme" | awk '
  /^## / { section = ($0 == "## How to start the application on a computer") }
  section { found = 1 }
  section || tolower($0) ~ /docker|compose|volume|<!--|<details/
  # Under another title the section would be left out without a word.
  END { if (!found) { print "README has no section with the title that check-readme.sh names." > "/dev/stderr"; exit 1 } }
' > "$work/readme.txt"; then
  echo "What README says about Docker is not read whole, so nothing is compared."
  exit 1
fi
tr -d '\r' < "$checked" > "$work/checked.txt"

if ! diff -u --label checked "$work/checked.txt" --label README "$work/readme.txt"; then
  echo "README says something else about Docker than the text that was checked. Look at what each changed command does and which project it chooses."
  echo "Only then change the same lines of .github/tests/readme-docker.txt by hand: the lines with + are those of README."
  exit 1
fi
echo "README says the same about Docker as the checked text."
