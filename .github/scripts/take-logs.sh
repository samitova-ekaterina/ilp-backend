#!/usr/bin/env bash
# Takes the log of every job of a finished run from GitHub into a folder, for the step that sends them to the storage of the logs.
# A skipped job has no log; a job that ended before its first step has none either and is named. A log that GitHub does not give is named and fails the
# step after the others are taken. Tested by the job Pipeline steps: .github/tests/pipeline-logs.bats.
set -eu
# A command can fail without a word; its text goes to the log as it stands here, without the values.
trap 'echo "A command of take-logs.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR

# RUN, ATTEMPT and COMMIT: the finished run; FOLDER: where the logs go; GITHUB_KEY: the key of this run, which only reads.
if [[ ! "${RUN:-}" =~ ^[0-9]+$ || ! "${ATTEMPT:-}" =~ ^[1-9][0-9]*$ || ! "${COMMIT:-}" =~ ^[0-9a-f]{40}$ ]]; then
  echo "The number of the run or of its attempt or its commit is missing; no log is taken."
  exit 1
fi
# shellcheck source-path=SCRIPTDIR source=job-list.sh
source "$(dirname "$0")/job-list.sh"
api="https://api.github.com/repos/$GITHUB_REPOSITORY/actions"
mkdir -p "$FOLDER"

# All the questions together take eight minutes at most, a single one two: the rest of the time of the job is for the sending.
take_seconds=480
try_seconds=120
start=$(date +%s)
deadline=$((start + take_seconds))

# from_github <address> <file>: one question with the time left; only a whole answer that is not empty stays in the file.
from_github() {
  local now left code
  now=$(date +%s) || return 1
  left=$((deadline - now))
  # The log itself lies at another address; curl does not send the key there.
  if ((left > 0)) && code=$(curl --proto '=https' --proto-redir '=https' --silent --show-error --fail --location \
    --max-time $((left < try_seconds ? left : try_seconds)) --header "Authorization: Bearer $GITHUB_KEY" --write-out '%{http_code}' --output "$2" "$1") \
    && [[ "$code" = 200 && -s "$2" ]]; then
    return 0
  fi
  rm -f "$2"
  return 1
}

# try_again <try>: right after a run its last logs can be late, so there are six tries, ten seconds apart, while there is time. A clock that fails
# here ends nothing: the next question reads the time again.
try_again() {
  local now
  now=$(date +%s) || now=0
  if (($1 >= 6 || now + 10 >= deadline)); then return 1; fi
  sleep 10
}

try=1
until from_github "$api/runs/$RUN/attempts/$ATTEMPT/jobs?per_page=100" "$FOLDER/jobs.json"; do
  try_again "$try" || break
  try=$((try + 1))
done
# A run has far fewer than 100 jobs; a longer list would be cut, so it stops the step. A list that is refused is not left to the next step.
if [[ ! -f "$FOLDER/jobs.json" ]] || ! is_list_of_the_run "$FOLDER/jobs.json"; then
  rm -f "$FOLDER/jobs.json"
  echo "GitHub did not give the whole list of the jobs of the run $RUN; no log is taken."
  exit 1
fi

# Every log is asked for once before any of them is asked for again, so one that hangs does not take the time of the others.
# So is the log of a job that GitHub does not show as ended yet: without it the logs of the run are not whole.
list=$(jq -r '.jobs[] | select(.conclusion != "skipped" and (.steps != [] or .conclusion == null)) | [.id, .name] | @tsv' "$FOLDER/jobs.json")
mapfile -t wanted < <(printf '%s' "$list")
jq -r '.jobs[] | select(.steps == [] and .conclusion != "skipped" and .conclusion != null) | "The job \(.name | gsub("[[:cntrl:]]"; " ")) ended before its first step (\(.conclusion)), so it has no log."' "$FOLDER/jobs.json"
all=${#wanted[@]}
try=1
while true; do
  missing=()
  for job in "${wanted[@]}"; do
    id=${job%%$'\t'*}
    if ! from_github "$api/jobs/$id/logs" "$FOLDER/$id.txt"; then missing+=("$job"); fi
  done
  wanted=("${missing[@]}")
  if [[ "${#wanted[@]}" -eq 0 ]] || ! try_again "$try"; then break; fi
  try=$((try + 1))
done
for job in "${wanted[@]}"; do
  echo "GitHub did not give the log of the job ${job#*$'\t'}."
done
taken=$((all - ${#wanted[@]}))
echo "Logs taken: $taken; not given by GitHub: ${#wanted[@]}."
if [[ "${#wanted[@]}" -gt 0 || "$taken" -eq 0 ]]; then exit 1; fi
