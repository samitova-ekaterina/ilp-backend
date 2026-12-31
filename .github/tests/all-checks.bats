#!/usr/bin/env bats
# The rule of the job All checks, with the results of the jobs written the way GitHub gives them.

setup() {
  load helpers
}

# results <decision or empty> <result of Changed files> <result of the others> [<job> <result>]...: the ten results.
results() {
  local json
  json=$(jq -n --arg only "$1" --arg first "$2" --arg rest "$3" '
    {changes: {result: $first, outputs: (if $only == "" then {} else {"markdown-only": $only} end)}}
    + (["style", "build", "tests", "mutation-parts", "mutation", "libraries", "image", "local-environment", "pipeline-steps"]
      | map({key: ., value: {result: $rest, outputs: {}}}) | from_entries)')
  shift 3
  while [[ $# -gt 0 ]]; do
    json=$(jq --arg job "$1" --arg result "$2" '.[$job].result = $result' <<< "$json")
    shift 2
  done
  export RESULTS="$json"
}

@test "a full run with every job green passes and lists the jobs in the log" {
  results false success success
  run bash "$ALL_CHECKS"
  assert_success
  assert_line "Every job must be green."
  assert_line "changes: success"
  assert_line "pipeline-steps: success"
  assert_line "The rule is met."
}

@test "a full run with a failed job fails" {
  results false success success tests failure
  run bash "$ALL_CHECKS"
  assert_failure
  assert_line "The rule is not met."
}

@test "a full run with a skipped job fails" {
  results false success success build skipped
  run bash "$ALL_CHECKS"
  assert_failure
  assert_line "The rule is not met."
}

@test "a full run with a cancelled job fails" {
  results false success success mutation cancelled
  run bash "$ALL_CHECKS"
  assert_failure
}

@test "each job counts: one that is not green fails a full run, one that is not skipped fails a run of .md files" {
  local job result
  for job in style build tests mutation-parts mutation libraries image local-environment pipeline-steps; do
    for result in failure cancelled skipped; do
      results false success success "$job" "$result"
      run bash "$ALL_CHECKS"
      assert_failure
      assert_line "The rule is not met."
    done
    for result in success failure cancelled; do
      results true success skipped "$job" "$result"
      run bash "$ALL_CHECKS"
      assert_failure
      assert_line "The rule is not met."
    done
  done
}

@test "only .md files changed and every other job skipped: the check passes" {
  results true success skipped
  run bash "$ALL_CHECKS"
  assert_success
  assert_line "Only .md files changed: the job Changed files must be green and every other job skipped."
  assert_line "The rule is met."
}

@test "only .md files changed, but a job ran anyway: the check fails" {
  results true success skipped style success
  run bash "$ALL_CHECKS"
  assert_failure
  assert_line "The rule is not met."
}

@test "only .md files changed, but a job failed: the check fails" {
  results true success skipped image failure
  run bash "$ALL_CHECKS"
  assert_failure
}

@test "only .md files changed, but the job Changed files is not green: the check fails" {
  results true failure skipped
  run bash "$ALL_CHECKS"
  assert_failure
}

@test "without a decision of Changed files every job must be green" {
  results "" failure skipped
  run bash "$ALL_CHECKS"
  assert_failure
  assert_line "Every job must be green."
}

@test "results without the job Changed files fail the check" {
  export RESULTS='{"style": {"result": "success", "outputs": {}}}'
  run bash "$ALL_CHECKS"
  assert_failure
  assert_line "The result of the job Changed files is missing."
}

@test "a command that fails without a word ends the check and is named: a decision that was not read is not taken for another one" {
  results true success skipped
  # jq lists the results, looks for the job Changed files and reads its decision.
  run_failing jq 1 '"-r .changes"*' "$ALL_CHECKS"
  assert_named all-checks.sh
  refute_line "Every job must be green."
}

@test "results that are not JSON fail the check" {
  export RESULTS='not json'
  run bash "$ALL_CHECKS"
  assert_failure
}
