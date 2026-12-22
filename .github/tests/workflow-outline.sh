#!/usr/bin/env bash
# Prints checks.yml without the comments, the settings of the actions (with) and their versions.
# After an intended change of the workflow, in bash (on Windows in Git Bash):
#   bash .github/tests/workflow-outline.sh > .github/tests/workflow-outline.txt
set -euo pipefail

awk '
  /^ *#/ || !NF { next }
  hidden && /^          / { next }
  { hidden = 0 }
  /^        with:$/ { hidden = 1; next }
  /^      (- |  )uses: / { sub(/@[^ ]*$/, "") }
  { print }
' "${1:-$(dirname "$0")/../workflows/checks.yml}"
