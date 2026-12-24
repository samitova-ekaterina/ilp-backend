#!/usr/bin/env bash
# The check of the list of the jobs that GitHub gives of a finished run, for take-logs.sh and write-to-teams.sh, which source this file.
# Tested through both of them: .github/tests/pipeline-logs.bats and .github/tests/teams-message.bats.

# is_list_of_the_run <file>: the file holds one whole list, and every job in it belongs to this run and its commit; otherwise it says what is wrong,
# by the place of the job in the list and without its texts. A job that a rerun did not repeat may keep the number of its earlier attempt; a later
# attempt than ours is not our list. A job that has not ended has no outcome yet, and one that succeeded has steps. Only the words of GitHub are
# taken for a state and an outcome: with another one a missing log would not be noticed. RUN, ATTEMPT and COMMIT: the finished run.
is_list_of_the_run() {
  local wrong
  wrong=$(jq -r -s --arg run "$RUN" --argjson attempt "$ATTEMPT" --arg commit "$COMMIT" '
    def whole: type == "number" and . >= 1 and . == floor;
    def status_of_github: IN("queued", "requested", "waiting", "pending", "in_progress", "completed");
    def outcome_of_github: IN("success", "failure", "cancelled", "skipped", "timed_out", "neutral", "action_required");
    if length != 1 or (.[0] | type) != "object" or (.[0].jobs | type) != "array" then "it is not one list of jobs"
    elif .[0].total_count != (.[0].jobs | length) then "it does not hold as many jobs as it says"
    else (.[0].jobs | map(.id?)) as $ids
      | first((.[0].jobs | to_entries[]) as {$key, $value} | $value
        | (if type != "object" then "form"
          elif (.id | whole | not) or ($ids | index($value.id)) < $key then "id"
          elif .run_id != ($run | tonumber) then "run_id"
          elif .head_sha != $commit then "head_sha"
          elif (.run_attempt | whole | not) or .run_attempt > $attempt then "run_attempt"
          elif (.name | type) != "string" or .name == "" then "name"
          elif .status | status_of_github | not then "status"
          elif .conclusion != null and ((.conclusion | outcome_of_github | not) or .status != "completed") then "conclusion"
          elif (.steps | type) != "array" or (.steps == [] and .conclusion == "success") then "steps"
          else empty end)
        | "the job in place \($key + 1) has a wrong \(.)") // "" end' "$1" 2> /dev/null) || wrong="it cannot be read"
  if [[ -z "$wrong" ]]; then return 0; fi
  echo "The list of the jobs is refused: $wrong."
  return 1
}
