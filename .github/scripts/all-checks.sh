#!/usr/bin/env bash
# The rule of the job All checks, the one check that the branch rule requires. When the job Changed files found only
# .md files, it must be green and every other job skipped; otherwise every job must be green.
# Tested by the job Pipeline steps: .github/tests/all-checks.bats.
set -eu
# A command can fail without a word; its text goes to the log as it stands here, without the values.
trap 'echo "A command of all-checks.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR

# RESULTS: the results of the jobs that All checks waits for, as GitHub gives them in toJSON(needs).
echo "$RESULTS" | jq -r 'to_entries[] | "\(.key): \(.value.result)"'
if ! jq -e 'has("changes")' <<< "$RESULTS" > /dev/null; then
  echo "The result of the job Changed files is missing."
  exit 1
fi
markdown_only=$(jq -r '.changes.outputs["markdown-only"] // empty' <<< "$RESULTS")
if [[ "$markdown_only" = true ]]; then
  echo "Only .md files changed: the job Changed files must be green and every other job skipped."
  rule='.changes.result == "success" and all(to_entries[] | select(.key != "changes"); .value.result == "skipped")'
else
  echo "Every job must be green."
  rule='all(.[]; .result == "success")'
fi
if ! jq -e "$rule" <<< "$RESULTS" > /dev/null; then
  echo "The rule is not met."
  exit 1
fi
echo "The rule is met."
