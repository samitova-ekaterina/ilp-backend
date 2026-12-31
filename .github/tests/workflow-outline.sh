#!/usr/bin/env bash
# Prints checks.yml without the comments and the versions of the actions.
# After an intended change of the workflow, in bash (on Windows in Git Bash):
#   bash .github/tests/workflow-outline.sh > .github/tests/workflow-outline.txt
set -euo pipefail

awk '
  /^ *#/ || !NF { next }
  /^      (- |  )uses: / { sub(/@[^ ]*$/, "") }
  { print }
' "${1:-$(dirname "$0")/../workflows/checks.yml}"
