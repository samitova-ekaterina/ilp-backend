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

# jobs_are <jobs>: the list of the jobs that GitHub gives of the run; what a job does not say of itself is filled in as it is in a right list.
jobs_are() {
  jq -c --arg commit "$COMMIT" 'to_entries | map(.key as $key | .value
      | if type == "object" then {id: ($key + 1), run_id: 77, run_attempt: 2, head_sha: $commit, status: "completed", steps: [{number: 1}]} + . else . end)
    | {total_count: length, jobs: .}' <<< "[$1]" > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs"
}

# write_to_teams [<name>=<value>]...: runs the script with these values, with an empty Teams and an empty list of calls, so that no test reads
# the card of an earlier run. Exactly one card must come, and the step must be green.
write_to_teams() {
  rm -f "$FAKE_DOCKER/teams"
  : > "$FAKE_DOCKER/curl-calls"
  run env "$@" bash "$WRITE_TO_TEAMS"
  assert_success
  assert_equal "${lines[-1]}" "Teams took the message about the run 77."
  assert_equal "$(curl_calls 'POST https://teams.example.test/')" 1
}

# deployment: what the card of the last run says of the deployment, empty when it does not name it.
deployment() { facts | sed -n 's/^Deployment: //p'; }

# facts: the facts of the card that Teams got, one per line.
facts() { jq -r '.attachments[0].content.body[1].facts[] | "\(.title): \(.value)"' "$FAKE_DOCKER/teams"; }

@test "a green run of develop gives one card with the repository, the branch, the commit, the outcome, the deployment and the link" {
  write_to_teams
  assert_equal "$(facts)" "$(printf '%s\n' 'Repository: samitova-ekaterina/ilp-backend' 'Branch: develop' 'Commit: 0123456' 'Outcome: success' 'Deployment: success')"
  assert_equal "$(jq -c '[.type, (.attachments | length), .attachments[0].contentType] + (.attachments[0].content | [.type, .version, (.body | length), .body[0].type, .body[0].text, .body[1].type])' "$FAKE_DOCKER/teams")" \
    '["message",1,"application/vnd.microsoft.card.adaptive","AdaptiveCard","1.4",2,"TextBlock","Pipeline: success","FactSet"]'
  assert_equal "$(jq -c '.attachments[0].content.actions' "$FAKE_DOCKER/teams")" "[{\"type\":\"Action.OpenUrl\",\"title\":\"Open the run\",\"url\":\"$RUN_URL\"}]"
}

@test "a message comes about a red run of any branch and about every run of develop and main, and names the deployment only for these runs" {
  local event branch conclusion messages questions named
  while read -r event branch conclusion messages questions; do
    rm -f "$FAKE_DOCKER/teams"
    : > "$FAKE_DOCKER/curl-calls"
    run env EVENT="$event" BRANCH="$branch" CONCLUSION="$conclusion" bash "$WRITE_TO_TEAMS"
    assert_success
    named=0
    if [[ -f "$FAKE_DOCKER/teams" ]]; then named=$(facts | grep -c '^Deployment: ' || true); fi
    # The number of the messages, of the questions to GitHub and of the lines about the deployment.
    assert_equal "$event $branch $conclusion $(curl_calls 'POST ') $(curl_calls 'GET ') $named" "$event $branch $conclusion $messages $questions $questions"
  done << 'EOT'
pull_request feature/a failure 1 0
pull_request feature/a timed_out 1 0
pull_request feature/a startup_failure 1 0
pull_request feature/a success 0 0
pull_request feature/a cancelled 0 0
pull_request feature/a action_required 0 0
pull_request feature/a neutral 0 0
pull_request feature/a stale 0 0
pull_request feature/a skipped 0 0
workflow_dispatch feature/a failure 1 0
push v0.1.0 failure 1 0
push v0.1.0 success 0 0
pull_request develop success 0 0
pull_request develop failure 1 0
pull_request main success 0 0
pull_request main failure 1 0
workflow_dispatch feature/a success 0 0
push develop-2 success 0 0
push develop-2 failure 1 0
push develop success 1 1
push develop cancelled 1 1
push develop failure 1 1
push develop stale 1 1
push main success 1 1
push main failure 1 1
workflow_dispatch develop success 1 1
workflow_dispatch develop failure 1 1
workflow_dispatch main success 1 1
workflow_dispatch main failure 1 1
EOT
}

@test "the colour and the words of the outcome fit it, also when GitHub gives none" {
  local conclusion colour words
  while IFS='|' read -r conclusion colour words; do
    write_to_teams CONCLUSION="$conclusion"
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

@test "the outcome of the deployment is told as GitHub gives it, also when there was none" {
  local jobs said
  while IFS='|' read -r jobs said; do
    jobs_are "$jobs"
    write_to_teams
    assert_equal "$jobs: $(deployment)" "$jobs: $said"
  done << 'EOT'
{"name":"Deploy to Render","conclusion":"failure"}|failure
{"name":"Deploy to Render","conclusion":"timed_out"}|timed out
{"name":"Deploy to Render","conclusion":"cancelled"}|cancelled
{"name":"Deploy to Render","conclusion":"skipped"}|no deployment
{"name":"Build","conclusion":"success"},{"name":"Deploy to Render","conclusion":"success"}|success
{"name":"Build","conclusion":"success","run_attempt":1},{"name":"Deploy to Render","conclusion":"success"}|success
{"name":"Deploy to Render","conclusion":"success","run_attempt":1}|success
EOT
  # A run that could not start has no jobs, so it deployed nothing.
  jobs_are ''
  write_to_teams CONCLUSION=startup_failure
  assert_equal "$(deployment)" "no deployment"
  jobs_are '{"name":"Deploy to Render","conclusion":"failure"}'
  write_to_teams BRANCH=main
  assert_equal "$(deployment)" failure
}

@test "the outcome of the deployment is unknown when GitHub does not tell it or tells it of something else" {
  local jobs list conclusion
  while read -r jobs; do
    jobs_are "$jobs"
    write_to_teams
    assert_equal "$jobs: $(deployment)" "$jobs: unknown"
  done << 'EOT'
{"name":"Deploy to Render","conclusion":null}
{"name":"Deploy to Render","conclusion":{"a":1}}
{"name":"Deploy to Render","conclusion":"success\n"}
{"name":"Deploy to Render","conclusion":"success","status":"in_progress"}
{"name":"Deploy to Render","conclusion":"success"},{"name":"Deploy to Render","conclusion":"failure"}
{"name":"Build","conclusion":"failure"}

EOT
  # Lists that are cut, that are not one list, and those of a run that could not start.
  jobs_are '{"name":"Deploy to Render","conclusion":"success"}'
  list=$(cat "$FAKE_DOCKER/github/runs_77_attempts_2_jobs")
  for conclusion in success startup_failure; do
    for jobs in 'not JSON' '{}' '[]' '' "$list $list" "${list/'"total_count":1'/'"total_count":3'}" "${list/'"total_count":1,'/}" \
      '{"total_count":3,"jobs":[]}' '{"jobs":[]}'; do
      echo "$jobs" > "$FAKE_DOCKER/github/runs_77_attempts_2_jobs"
      write_to_teams CONCLUSION="$conclusion"
      assert_equal "$conclusion $jobs: $(deployment)" "$conclusion $jobs: unknown"
    done
  done
}

@test "a list with a job that is not of this run, its attempt and its commit, or that lacks a value, is not believed" {
  local other
  while read -r other; do
    jobs_are "{\"name\":\"Deploy to Render\",\"conclusion\":\"success\"},$other"
    write_to_teams
    assert_equal "$other: $(deployment)" "$other: unknown"
  done << 'EOT'
{"name":"Build","conclusion":"success","run_id":99}
{"name":"Build","conclusion":"success","run_id":null}
{"name":"Build","conclusion":"success","head_sha":"fffffffffffffffffffffffffffffffffffffff0"}
{"name":"Build","conclusion":"success","head_sha":null}
{"name":"Build","conclusion":"success","run_attempt":3}
{"name":"Build","conclusion":"success","run_attempt":0}
{"name":"Build","conclusion":"success","run_attempt":null}
{"name":"Build","conclusion":"success","run_attempt":"2"}
{"name":"Build","conclusion":"success","id":null}
{"name":"Build","conclusion":"success","steps":{}}
{"name":"Build","conclusion":"failure","steps":null}
{"name":"Build","conclusion":"success","steps":[]}
{"conclusion":"success"}
{"name":"","conclusion":"success"}
{"name":"Build","conclusion":7}
"Build"
EOT
  # The deployment itself of another run, attempt or commit.
  for other in '"run_id":99' '"run_attempt":3' '"head_sha":"fffffffffffffffffffffffffffffffffffffff0"'; do
    for conclusion in success skipped; do
      jobs_are "{\"name\":\"Deploy to Render\",\"conclusion\":\"$conclusion\",$other}"
      write_to_teams
      assert_equal "$other: $(deployment)" "$other: unknown"
    done
  done
  # One number of two jobs.
  jobs_are '{"name":"Build","conclusion":"success","id":5},{"name":"Deploy to Render","conclusion":"success","id":5}'
  write_to_teams
  assert_equal "$(deployment)" unknown
}

@test "a redirect, an error and a transfer that breaks off after a right list do not tell the deployment, and the message goes all the same" {
  local jobs="$FAKE_DOCKER/github/runs_77_attempts_2_jobs" ends
  echo 302 > "$jobs.http"
  write_to_teams
  assert_equal "$(deployment)" unknown
  rm "$jobs.http"
  for ends in 18 28; do
    echo "$ends" > "$jobs.exit"
    write_to_teams
    assert_equal "$ends: $(deployment)" "$ends: unknown"
  done
  rm "$jobs.exit"
  echo 1 > "$jobs.fails"
  write_to_teams
  assert_equal "$(deployment)" unknown
  # The same list is believed when nothing is wrong.
  write_to_teams
  assert_equal "$(deployment)" success
}

# shellcheck disable=SC2016 # the name keeps its $ sign and its backquotes
@test "the name of a branch stays one text of the card, whatever it holds" {
  write_to_teams BRANCH='feature/"},{"a":"$(id)`id`\n' EVENT=pull_request CONCLUSION=failure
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

@test "the message counts as taken when any try was answered with 200 or 202, and it is not sent again after that" {
  local answers tries
  while IFS='|' read -r answers tries; do
    tr ',' '\n' <<< "$answers" > "$FAKE_DOCKER/teams.answers"
    : > "$FAKE_DOCKER/curl-calls"
    run bash "$WRITE_TO_TEAMS"
    assert_success
    assert_output "Teams took the message about the run 77."
    assert_equal "$answers: $(curl_calls 'POST ')" "$answers: $tries"
  done << 'EOT'
200|1
202|1
202 18,400|1
202 28,400|1
200 28,429|1
503,202|2
000 28,000 7,200|3
429,500,502,504,200|5
EOT
  assert_equal "$(tail -n 1 "$FAKE_DOCKER/sleeps")" 15
}

@test "without 200 or 202 the step is red, names every answer, and shows neither the address nor the text of the answer" {
  local answers tries came said words
  while IFS='|' read -r answers tries came said; do
    tr ',' '\n' <<< "$answers" > "$FAKE_DOCKER/teams.answers"
    : > "$FAKE_DOCKER/curl-calls"
    run bash "$WRITE_TO_TEAMS"
    assert_failure
    words="Teams did not confirm that it took the message, but the message may have come."
    if [[ "$came" = no ]]; then words="Teams could not be reached, and the message has not come."; fi
    assert_output "$words Its answers: $said"
    assert_equal "$answers: $(curl_calls 'POST ')" "$answers: $tries"
  done << 'EOT'
400|1|maybe|400
401|1|maybe|401
302|1|maybe|302
201|1|maybe|201
204|1|maybe|204
000 28,400|2|maybe|none (curl 28), 400
000 28,401|2|maybe|none (curl 28), 401
429|5|maybe|429, 429, 429, 429, 429
408,500,400|3|maybe|408, 500, 400
000 28|3|maybe|none (curl 28), none (curl 28), none (curl 28)
000 52|1|maybe|none (curl 52)
000 60|1|maybe|none (curl 60)
400 18|1|maybe|400
400 28|1|maybe|400
000 6|5|no|none (curl 6), none (curl 6), none (curl 6), none (curl 6), none (curl 6)
000 7|5|no|none (curl 7), none (curl 7), none (curl 7), none (curl 7), none (curl 7)
000 28,000 7|5|maybe|none (curl 28), none (curl 7), none (curl 7), none (curl 7), none (curl 7)
EOT
}

@test "the time limit of the job holds the question to GitHub, the message with its last try, and five minutes more" {
  local limit asking sending try started
  limit=$(sed -n '/^  write:$/,$ s/^    timeout-minutes: \([0-9][0-9]*\)$/\1/p' "$LOGS_WORKFLOW")
  asking=$(grep -o -E -e '--(retry-)?max-time [0-9]+' "$WRITE_TO_TEAMS" | awk '{ sum += $2 } END { print sum }')
  sending=$(sed -n 's/^send_seconds=\([0-9][0-9]*\)$/\1/p' "$WRITE_TO_TEAMS")
  try=$(sed -n 's/^try_seconds=\([0-9][0-9]*\)$/\1/p' "$WRITE_TO_TEAMS")
  assert_regex "$limit $asking $sending $try" '^[0-9]+ [0-9]+ [0-9]+ [0-9]+$'
  assert [ $((limit * 60)) -ge $((asking + sending + try + 300)) ]
  # The longest sending: no try is answered in its time.
  echo '000 28' > "$FAKE_DOCKER/teams.answers"
  started=$(cat "$FAKE_DOCKER/clock")
  run bash "$WRITE_TO_TEAMS"
  assert_failure
  assert [ $(($(cat "$FAKE_DOCKER/clock") - started)) -le $((sending + try)) ]
}

@test "the questions to GitHub and to Teams have a limit and stay on HTTPS, and the key of GitHub goes to GitHub only" {
  write_to_teams
  assert_equal "$(grep -c -e '^--proto =https .*--fail --max-time 20 --retry 3 .*--retry-max-time 60 --header Authorization: Bearer key-of-github .*api.github.com' "$FAKE_DOCKER/curl-arguments")" 1
  assert_equal "$(grep -c -e '^--proto =https --globoff .*--max-time 30 .*--header Content-Type: application/json .*teams.example.test' "$FAKE_DOCKER/curl-arguments")" 1
  assert_equal "$(grep 'teams.example.test' "$FAKE_DOCKER/curl-arguments" | grep -c -e key-of-github -e --location -e --retry)" 0
}
