#!/usr/bin/env bash
# Prints what README says about Docker: the whole section about the set on a computer and, from the rest, every line that names Docker or hides a part of the text.
# After an intended change of README try the commands, then write the list again, in bash (on Windows in Git Bash):
#   bash .github/tests/readme-docker.sh > .github/tests/readme-docker.txt
set -euo pipefail

tr -d '\r' < "${1:-$(dirname "$0")/../../README.md}" | awk '
  /^## / { section = ($0 == "## How to start the application on a computer") }
  section { found = 1 }
  section || tolower($0) ~ /docker|<!--|<details/
  # Under another title the section would leave the list without a word.
  END { if (!found) { print "README has no section with the title that readme-docker.sh names." > "/dev/stderr"; exit 1 } }
'
