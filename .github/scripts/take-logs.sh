#!/usr/bin/env bash
# Takes the log of every job of a finished run from GitHub into a folder, for the step that sends them to the storage of the logs.
# A job that was skipped, or stopped before its first step, has no log. A log that GitHub does not give is named and fails the
# step after the others are taken. Tested by the job Pipeline steps: .github/tests/pipeline-logs.bats.
set -eu

# RUN and ATTEMPT: the finished run; FOLDER: where the logs go; GITHUB_KEY: the key of this run, which only reads.
if [[ ! "${RUN:-}" =~ ^[0-9]+$ || ! "${ATTEMPT:-}" =~ ^[0-9]+$ ]]; then
  echo "The number of the run or of its attempt is missing; no log is taken."
  exit 1
fi
api="https://api.github.com/repos/$GITHUB_REPOSITORY/actions"
mkdir -p "$FOLDER"

# from_github <address> <file>: right after a run its last logs can be late, so a failure or an empty answer is tried again, six times in all.
from_github() {
  local try
  for try in 1 2 3 4 5 6; do
    if [[ "$try" -gt 1 ]]; then sleep 10; fi
    # The log itself lies at another address; curl does not send the key there.
    if curl --proto '=https' --proto-redir '=https' --silent --show-error --fail --location --max-time 120 \
      --header "Authorization: Bearer $GITHUB_KEY" --output "$2" "$1" && [[ -s "$2" ]]; then
      return 0
    fi
  done
  rm -f "$2"
  return 1
}

# A run has far fewer than 100 jobs; a longer list would be cut, so it stops the step.
if ! from_github "$api/runs/$RUN/attempts/$ATTEMPT/jobs?per_page=100" "$FOLDER/jobs.json" \
  || ! jq -e -s 'length == 1 and (.[0].jobs | type == "array") and .[0].total_count == (.[0].jobs | length)' "$FOLDER/jobs.json" > /dev/null; then
  echo "GitHub did not give the whole list of the jobs of the run $RUN; no log is taken."
  exit 1
fi

taken=0
lost=0
while IFS=$'\t' read -r id name; do
  if from_github "$api/jobs/$id/logs" "$FOLDER/$id.txt"; then
    taken=$((taken + 1))
  else
    lost=$((lost + 1))
    echo "GitHub did not give the log of the job $name."
  fi
done < <(jq -r '.jobs[] | select(.conclusion != "skipped" and ((.steps // []) | length) > 0) | [.id, .name] | @tsv' "$FOLDER/jobs.json")
echo "Logs taken: $taken; not given by GitHub: $lost."
if [[ "$lost" -gt 0 || "$taken" -eq 0 ]]; then exit 1; fi
