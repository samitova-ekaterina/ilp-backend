#!/usr/bin/env bats
# The script that writes about a finished run to Teams, with a fake curl that plays GitHub and Teams.

setup() {
  load helpers
  prepare_step
  use_fake_curl
  mkdir "$FAKE_DOCKER/github"
  export GITHUB_REPOSITORY=samitova-ekaterina/ilp-backend GITHUB_KEY=key-of-github
  export RUN=77 ATTEMPT=2 EVENT=push BRANCH=develop COMMIT=0123456789abcdef0123456789abcdef01234567 CONCLUSION=success
  export RUN_URL=https://github.com/samitova-ekaterina/ilp-backend/actions/runs/77
  export TEAMS_WEBHOOK_URL='https://teams.example.test/workflows/1?sp=%2Ftriggers&sig=secret-part'
  jobs_are '{"name":"Build","conclusion":"success"},{"name":"Deploy to Render","conclusion":"success"}'
}

teardown() { check_fake_commands; }

# jobs_are <jobs>: the list of the jobs that GitHub gives of the run; a job without a number of its run gets the right one.
jobs_are() { jq -c 'map(if type == "object" then {run_id: 77} + . else . end) | {total_count: length, jobs: .}' <<< "[$1]" > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs"; }

# facts: the facts of the card that Teams got, one per line.
facts() { jq -r '.attachments[0].content.body[1].facts[] | "\(.title): \(.value)"' "$FAKE_DOCKER/teams"; }

@test "a green run of develop gives one card with the repository, the branch, the commit, the outcome, the deployment and the link" {
  run bash "$WRITE_TO_TEAMS"
  assert_success
  assert_output "Teams took the message about the run 77."
  assert_equal "$(facts)" "$(printf '%s\n' 'Repository: samitova-ekaterina/ilp-backend' 'Branch: develop' 'Commit: 0123456' 'Outcome: success' 'Deployment: success')"
  assert_equal "$(jq -c '[.type, (.attachments | length), .attachments[0].contentType, .attachments[0].content.type, .attachments[0].content.body[0].text]' "$FAKE_DOCKER/teams")" \
    '["message",1,"application/vnd.microsoft.card.adaptive","AdaptiveCard","Pipeline: success"]'
  assert_equal "$(jq -c '.attachments[0].content.actions' "$FAKE_DOCKER/teams")" "[{\"type\":\"Action.OpenUrl\",\"title\":\"Open the run\",\"url\":\"$RUN_URL\"}]"
  assert_equal "$(curl_calls 'POST https://teams.example.test/')" 1
}

@test "a message comes about a red run of any branch and about every run of develop and main, but not of a pull request between them" {
  local event branch conclusion messages
  while read -r event branch conclusion messages; do
    rm -f "$FAKE_DOCKER/teams"
    : > "$FAKE_DOCKER/curl-calls"
    run env EVENT="$event" BRANCH="$branch" CONCLUSION="$conclusion" bash "$WRITE_TO_TEAMS"
    assert_success
    assert_equal "$event $branch $conclusion $(curl_calls 'POST ')" "$event $branch $conclusion $messages"
  done << 'EOT'
pull_request feature/a failure 1
pull_request feature/a timed_out 1
pull_request feature/a startup_failure 1
pull_request feature/a success 0
pull_request feature/a cancelled 0
pull_request feature/a action_required 0
pull_request feature/a neutral 0
pull_request feature/a stale 0
pull_request feature/a skipped 0
workflow_dispatch feature/a failure 1
push v0.1.0 failure 1
push v0.1.0 success 0
pull_request develop success 0
pull_request develop failure 1
workflow_dispatch feature/a success 0
push develop-2 success 0
push develop cancelled 1
push develop failure 1
push develop stale 1
push main success 1
workflow_dispatch develop success 1
workflow_dispatch main success 1
EOT
}

@test "the colour and the words of the outcome fit it, also when GitHub gives none" {
  local conclusion colour words
  while IFS='|' read -r conclusion colour words; do
    run env CONCLUSION="$conclusion" bash "$WRITE_TO_TEAMS"
    assert_success
    assert_equal "$(jq -r '.attachments[0].content.body[0] | "\(.color) \(.text)"' "$FAKE_DOCKER/teams")" "$colour Pipeline: $words"
    assert_equal "$(facts | sed -n 4p)" "Outcome: $words"
  done << 'EOT'
success|Good|success
failure|Attention|failure
timed_out|Attention|timed out
cancelled|Warning|cancelled
|Warning|unknown
EOT
}

@test "the job whose outcome the message tells stands under this name in the workflow Checks" {
  local name
  name=$(sed -n 's/.*select(\.name == "\([^"]*\)").*/\1/p' "$WRITE_TO_TEAMS")
  assert_equal "$name" "Deploy to Render"
  assert_equal "$(tr -d '\r' < "$WORKFLOW" | grep -c -x "    name: $name")" 1
}

@test "the outcome of the deployment is told for develop and main only, also when there was none or GitHub does not tell it" {
  local jobs said answer
  while IFS='|' read -r jobs said; do
    jobs_are "$jobs"
    run bash "$WRITE_TO_TEAMS"
    assert_success
    assert_equal "$(facts | tail -n 1)" "Deployment: $said"
  done << 'EOT'
{"name":"Deploy to Render","conclusion":"failure"}|failure
{"name":"Deploy to Render","conclusion":"timed_out"}|timed out
{"name":"Deploy to Render","conclusion":"skipped"}|no deployment
{"name":"Deploy to Render","conclusion":null}|unknown
{"name":"Deploy to Render","conclusion":{"a":1}}|unknown
{"name":"Deploy to Render","conclusion":"success\n"}|unknown
{"name":"Deploy to Render","conclusion":"success"},{"name":"Deploy to Render","conclusion":"failure"}|unknown
{"conclusion":"failure"}|unknown
{"name":"","conclusion":"failure"}|unknown
"Build"|unknown
{"name":"Deploy to Render","conclusion":"cancelled"}|cancelled
{"name":"Build","conclusion":"failure"}|unknown
{"name":"Deploy to Render","conclusion":"success","run_id":99}|unknown
|unknown
EOT
  # A run that could not start has no jobs, so it deployed nothing.
  CONCLUSION=startup_failure run bash "$WRITE_TO_TEAMS"
  assert_success
  assert_equal "$(facts | tail -n 1)" "Deployment: no deployment"
  jobs_are '{"name":"Deploy to Render","conclusion":"failure"}'
  BRANCH=main run bash "$WRITE_TO_TEAMS"
  assert_success
  assert_equal "$(facts | tail -n 1)" "Deployment: failure"
  for answer in 'not JSON' '{}' '{"total_count":3,"jobs":[]}' ''; do
    echo "$answer" > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs"
    run bash "$WRITE_TO_TEAMS"
    assert_success
    assert_equal "$(facts | tail -n 1)" "Deployment: unknown"
  done
  # A redirect with a right list is no answer.
  jobs_are '{"name":"Deploy to Render","conclusion":"success"}'
  echo 302 > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs.http"
  run bash "$WRITE_TO_TEAMS"
  assert_success
  assert_equal "$(facts | tail -n 1)" "Deployment: unknown"
  rm "$FAKE_DOCKER/github/runs_77_attempts_2_jobs.http"
  echo 1 > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs.fails"
  run bash "$WRITE_TO_TEAMS"
  assert_success
  assert_equal "$(facts | tail -n 1)" "Deployment: unknown"
  : > "$FAKE_DOCKER/curl-calls"
  EVENT=pull_request BRANCH=feature/a CONCLUSION=failure run bash "$WRITE_TO_TEAMS"
  assert_success
  assert_equal "$(facts | tail -n 1)" "Outcome: failure"
  assert_equal "$(curl_calls 'GET ')" 0
}

@test "the name of a branch stays one text of the card, whatever it holds" {
  BRANCH='feature/"},{"a":"$(id)`id`\n' EVENT=pull_request CONCLUSION=failure run bash "$WRITE_TO_TEAMS"
  assert_success
  assert_equal "$(facts | sed -n 2p)" 'Branch: feature/"},{"a":"$(id)`id`\n'
  assert_equal "$(facts | wc -l)" 4
}

@test "without the secret nothing is sent and the step is not red; a wrong secret is red and is not printed" {
  local wrong
  TEAMS_WEBHOOK_URL='' run bash "$WRITE_TO_TEAMS"
  assert_success
  assert_output --partial "The messages to Teams are not set up"
  for wrong in 'http://teams.example.test/secret-part' 'secret-part' 'https://a.test/secret-part b' $'https://a.test/secret-part\nb'; do
    TEAMS_WEBHOOK_URL="$wrong" run bash "$WRITE_TO_TEAMS"
    assert_failure
    assert_output "The secret TEAMS_WEBHOOK_URL is not one address that begins with https://. No message is sent."
  done
  assert_equal "$(curl_calls .)" 0
}

@test "202 is taken too, also when its answer breaks off; a refusal, a redirect and no answer make the step red, and the address is not printed" {
  local answer
  echo 202 > "$FAKE_DOCKER/teams.code"
  run bash "$WRITE_TO_TEAMS"
  assert_success
  touch "$FAKE_DOCKER/teams.cut"
  run bash "$WRITE_TO_TEAMS"
  assert_success
  assert_output "Teams took the message about the run 77."
  rm "$FAKE_DOCKER/teams.cut"
  echo 000 > "$FAKE_DOCKER/teams.code"
  run bash "$WRITE_TO_TEAMS"
  assert_failure
  assert_output "Teams did not answer. The message may have come all the same."
  for answer in 400 401 429 500 302 201 204; do
    echo "$answer" > "$FAKE_DOCKER/teams.code"
    run bash "$WRITE_TO_TEAMS"
    assert_failure
    assert_output "Teams did not take the message. The code of the answer: $answer"
  done
}

@test "the time limit of the job holds the question to GitHub, the message with their last tries, and five minutes more" {
  local limit seconds
  limit=$(sed -n '/^  write:$/,$ s/^    timeout-minutes: \([0-9][0-9]*\)$/\1/p' "$LOGS_WORKFLOW")
  seconds=$(grep -o -E -e '--(retry-)?max-time [0-9]+' "$WRITE_TO_TEAMS" | awk '{ sum += $2 } END { print sum }')
  assert_regex "$limit $seconds" '^[0-9]+ [0-9]+$'
  assert [ $((limit * 60)) -ge $((seconds + 300)) ]
}

@test "the questions to GitHub and to Teams have a limit and stay on HTTPS, and the key of GitHub goes to GitHub only" {
  run bash "$WRITE_TO_TEAMS"
  assert_success
  assert_equal "$(grep -c -e '^--proto =https .*--fail --max-time 20 --retry 3 .*--retry-max-time 60 --header Authorization: Bearer key-of-github .*api.github.com' "$FAKE_DOCKER/curl-arguments")" 1
  assert_equal "$(grep -c -e '^--proto =https --globoff .*--max-time 30 --retry 4 .*--retry-max-time 120 --retry-connrefused .*--header Content-Type: application/json .*teams.example.test' "$FAKE_DOCKER/curl-arguments")" 1
  assert_equal "$(grep 'teams.example.test' "$FAKE_DOCKER/curl-arguments" | grep -c -e key-of-github -e --location)" 0
}
