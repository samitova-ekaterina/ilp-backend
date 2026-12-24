#!/usr/bin/env bash
# The check of the list of the jobs that GitHub gives of a finished run, for take-logs.sh and write-to-teams.sh, which source this file.
# Tested through both of them: .github/tests/pipeline-logs.bats and .github/tests/teams-message.bats.

# is_list_of_the_run <file>: the file holds one whole list, and every job in it belongs to this run and its commit. A job that a rerun did not
# repeat may keep the number of its earlier attempt; a later attempt than ours is not our list. A job that succeeded has steps. RUN, ATTEMPT and COMMIT: the finished run.
is_list_of_the_run() {
  jq -e -s --arg run "$RUN" --argjson attempt "$ATTEMPT" --arg commit "$COMMIT" '
    length == 1 and (.[0] | type) == "object" and (.[0].jobs | type) == "array" and .[0].total_count == (.[0].jobs | length)
    and all(.[0].jobs[]; type == "object" and (.id | type) == "number" and (.run_id | tostring) == $run and .head_sha == $commit
      and (.run_attempt | type) == "number" and .run_attempt >= 1 and .run_attempt <= $attempt
      and (.name | type) == "string" and .name != "" and (.conclusion | type | IN("string", "null")) and (.steps | type) == "array" and (.steps != [] or .conclusion != "success"))
    and (.[0].jobs | (map(.id) | unique | length) == length)' "$1" > /dev/null 2>&1
}
