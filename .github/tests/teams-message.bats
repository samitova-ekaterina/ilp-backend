#!/usr/bin/env bats
# The script that writes about a finished run to Teams, with a fake curl that plays GitHub and Teams.

setup() {
  load helpers
  prepare_step
  use_fake_curl
  mkdir "$FAKE_DOCKER/github"
  export GITHUB_REPOSITORY=samitova-ekaterina/ilp-backend GITHUB_KEY=key-of-github
  export RUN=77 ATTEMPT=2 EVENT=push BRANCH=develop CONCLUSION=success
  # The commit of the finished run; GITHUB_SHA is the last commit of develop, as in a real run of the workflow.
  export COMMIT=5e0c1b79a2d4f6835e0c1b79a2d4f6835e0c1b79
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
  assert_equal "${output##*$'\n'}" "Teams took the message about the run 77."
  assert_equal "$(curl_calls 'POST https://teams.example.test/')" 1
}

# the_card_is <outcome> <branch> <deployment>: the whole message that Teams got, every field of it; without a deployment the card does not name it.
the_card_is() {
  local colour=Warning wanted
  case "$1" in success) colour=Good ;; failure | timed_out | startup_failure) colour=Attention ;; esac
  wanted=$(command jq -S -n --arg words "${1//_/ }" --arg colour "$colour" --arg branch "$2" --arg deployment "$3" --arg url "$RUN_URL" --arg repository "$GITHUB_REPOSITORY" '
    {type: "message", attachments: [{contentType: "application/vnd.microsoft.card.adaptive", contentUrl: null, content: {
      "$schema": "https://adaptivecards.io/schemas/adaptive-card.json", type: "AdaptiveCard", version: "1.4",
      body: [{type: "TextBlock", size: "Medium", weight: "Bolder", wrap: true, text: ("Pipeline: " + $words), color: $colour},
        {type: "FactSet", facts: ([["Repository", $repository], ["Branch", $branch], ["Commit", "5e0c1b7"], ["Outcome", $words], ["Deployment", $deployment]]
          | map(select(.[1] != "") | {title: .[0], value: .[1]}))}],
      actions: [{type: "Action.OpenUrl", title: "Open the run", url: $url}]}}]}')
  assert_equal "$(jq -S . "$FAKE_DOCKER/teams")" "$wanted"
}

# facts: the facts of the card that Teams got, one per line.
facts() { jq -r '.attachments[0].content.body[1].facts[] | "\(.title): \(.value)"' "$FAKE_DOCKER/teams"; }

@test "a green run of develop gives one card with the repository, the branch, the commit, the outcome, the deployment and the link" {
  write_to_teams
  assert_equal "$(facts)" "$(printf '%s\n' 'Repository: samitova-ekaterina/ilp-backend' 'Branch: develop' 'Commit: 5e0c1b7' 'Outcome: success' 'Deployment: success')"
  assert_equal "$(jq -c '[.type, (.attachments | length), .attachments[0].contentType] + (.attachments[0].content | [.type, .version, (.body | length), .body[0].type, .body[0].text, .body[1].type])' "$FAKE_DOCKER/teams")" \
    '["message",1,"application/vnd.microsoft.card.adaptive","AdaptiveCard","1.4",2,"TextBlock","Pipeline: success","FactSet"]'
  assert_equal "$(jq -c '.attachments[0].content.actions' "$FAKE_DOCKER/teams")" "[{\"type\":\"Action.OpenUrl\",\"title\":\"Open the run\",\"url\":\"$RUN_URL\"}]"
}

@test "a message comes about a red run of any branch and about every run of develop and main, and names the deployment only for these runs" {
  local event branch conclusion messages questions
  while read -r event branch conclusion messages questions; do
    rm -f "$FAKE_DOCKER/teams"
    : > "$FAKE_DOCKER/curl-calls"
    run env EVENT="$event" BRANCH="$branch" CONCLUSION="$conclusion" bash "$WRITE_TO_TEAMS"
    assert_success
    # The number of the messages and of the questions to GitHub.
    assert_equal "$event $branch $conclusion $(curl_calls 'POST ') $(curl_calls 'GET ')" "$event $branch $conclusion $messages $questions"
    if [[ "$messages" -eq 1 ]]; then the_card_is "$conclusion" "$branch" "$(if [[ "$questions" -eq 1 ]]; then echo success; fi)"; fi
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
    the_card_is "${conclusion:-unknown}" develop success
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
    the_card_is success develop "$said"
  done << 'EOT'
{"name":"Deploy to Render","conclusion":"failure"}|failure
{"name":"Deploy to Render","conclusion":"timed_out"}|timed out
{"name":"Deploy to Render","conclusion":"cancelled"}|cancelled
{"name":"Deploy to Render","conclusion":"neutral"}|neutral
{"name":"Deploy to Render","conclusion":"action_required"}|action required
{"name":"Deploy to Render","conclusion":"skipped"}|no deployment
{"name":"Build","conclusion":"success"},{"name":"Deploy to Render","conclusion":"success"}|success
{"name":"Build","conclusion":"success","run_attempt":1},{"name":"Deploy to Render","conclusion":"success"}|success
{"name":"Deploy to Render","conclusion":"success","run_attempt":1}|success
{"name":"Build","conclusion":"success"},{"name":"Deploy to Render","conclusion":"skipped","steps":[]}|no deployment
{"name":"Build","conclusion":"skipped","steps":[]},{"name":"Deploy to Render","conclusion":"success"}|success
{"name":"Build","conclusion":"cancelled","steps":[]},{"name":"Deploy to Render","conclusion":"success"}|success
{"name":"Build","conclusion":"failure","steps":[]},{"name":"Deploy to Render","conclusion":"success"}|success
{"name":"Build","conclusion":null,"status":"in_progress"},{"name":"Deploy to Render","conclusion":"success"}|success
EOT
  # A run that could not start has no jobs, so it deployed nothing.
  jobs_are ''
  write_to_teams CONCLUSION=startup_failure
  the_card_is startup_failure develop "no deployment"
  jobs_are '{"name":"Deploy to Render","conclusion":"failure"}'
  write_to_teams BRANCH=main
  the_card_is success main failure
  # A deployment that was skipped does not change the outcome of a red run.
  jobs_are '{"name":"Deploy to Render","conclusion":"skipped","steps":[]}'
  write_to_teams CONCLUSION=failure
  the_card_is failure develop "no deployment"
}

@test "a repository whose runs deploy nothing gets a message with its own name and without a deployment, and GitHub is not asked about it" {
  local branch
  export GITHUB_REPOSITORY=samitova-ekaterina/ilp-frontend RUN_URL=https://github.com/samitova-ekaterina/ilp-frontend/actions/runs/77
  for branch in develop main; do
    write_to_teams DEPLOYS=false BRANCH="$branch"
    the_card_is success "$branch" ""
    assert_equal "$(curl_calls 'GET ')" 0
  done
  write_to_teams DEPLOYS=true
  the_card_is success develop success
}

@test "the outcome of the deployment is unknown when GitHub does not tell it or tells it of something else" {
  local jobs list conclusion
  while read -r jobs; do
    jobs_are "$jobs"
    for conclusion in success failure; do
      write_to_teams CONCLUSION="$conclusion"
      the_card_is "$conclusion" develop unknown
    done
  done << 'EOT'
{"name":"Deploy to Render","conclusion":null}
{"name":"Deploy to Render","conclusion":{"a":1}}
{"name":"Deploy to Render","conclusion":"success\n"}
{"name":"Deploy to Render","conclusion":null,"status":"in_progress"}
{"name":"Deploy to Render","conclusion":"success","status":"in_progress"}
{"name":"Deploy to Render","conclusion":"skipped","status":"in_progress"}
{"name":"Deploy to Render","conclusion":"success","run_attempt":1.5}
{"name":"Deploy to Render","conclusion":"success","id":1.5}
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
      the_card_is "$conclusion" develop unknown
      # The log of the job says why the outcome is not known.
      assert_line --regexp '^The list of the jobs is refused: it (is not one list of jobs|does not hold as many jobs as it says|cannot be read)\.$'
    done
  done
}

@test "a list with a job that is not of this run, its attempt and its commit, or that lacks a value, is not believed" {
  local other
  while read -r other; do
    jobs_are "{\"name\":\"Deploy to Render\",\"conclusion\":\"success\"},$other"
    write_to_teams
    the_card_is success develop unknown
    assert_line --partial "The list of the jobs is refused: the job in place 2 has a wrong "
  done << 'EOT'
{"name":"Build","conclusion":"success","run_id":99}
{"name":"Build","conclusion":"success","run_id":null}
{"name":"Build","conclusion":"success","head_sha":"fffffffffffffffffffffffffffffffffffffff0"}
{"name":"Build","conclusion":"success","head_sha":"5e0c1b7fffffffffffffffffffffffffffffffff"}
{"name":"Build","conclusion":"success","head_sha":"0123456789abcdef0123456789abcdef01234567"}
{"name":"Build","conclusion":"success","head_sha":null}
{"name":"Build","conclusion":"success","run_attempt":3}
{"name":"Build","conclusion":"success","run_attempt":0}
{"name":"Build","conclusion":"success","run_attempt":1.5}
{"name":"Build","conclusion":"success","run_attempt":null}
{"name":"Build","conclusion":"success","run_attempt":"2"}
{"name":"Build","conclusion":"success","id":null}
{"name":"Build","conclusion":"success","id":2.5}
{"name":"Build","conclusion":"success","id":0}
{"name":"Build","conclusion":"success","id":-1}
{"name":"Build","conclusion":"success","id":"2"}
{"name":"Build","conclusion":"success","status":"in_progress"}
{"name":"Build","conclusion":"success","status":null}
{"name":"Build","conclusion":null,"status":null}
{"name":"Build","conclusion":"success","steps":{}}
{"name":"Build","conclusion":"failure","steps":null}
{"name":"Build","conclusion":"success","steps":[]}
{"conclusion":"success"}
{"name":"","conclusion":"success"}
{"name":"Build","conclusion":7}
{"name":"Build","conclusion":""}
{"name":"Build","conclusion":"success\n"}
{"name":"Build","conclusion":"Success"}
{"name":"Build","conclusion":"passed"}
{"name":"Build","conclusion":null,"status":""}
{"name":"Build","conclusion":null,"status":"running"}
"Build"
EOT
  # The deployment itself of another run, attempt or commit.
  for other in '"run_id":99' '"run_attempt":3' '"head_sha":"fffffffffffffffffffffffffffffffffffffff0"'; do
    for conclusion in success skipped; do
      jobs_are "{\"name\":\"Deploy to Render\",\"conclusion\":\"$conclusion\",$other}"
      write_to_teams
      the_card_is success develop unknown
    done
  done
  # One number of two jobs.
  jobs_are '{"name":"Build","conclusion":"success","id":5},{"name":"Deploy to Render","conclusion":"success","id":5}'
  write_to_teams
  the_card_is success develop unknown
}

@test "a redirect, an error and a transfer that breaks off after a right list do not tell the deployment, and the message goes all the same" {
  local jobs="$FAKE_DOCKER/github/runs_77_attempts_2_jobs" ends conclusion
  for conclusion in success failure timed_out startup_failure cancelled; do
    echo 302 > "$jobs.http"
    write_to_teams CONCLUSION="$conclusion"
    the_card_is "$conclusion" develop unknown
    rm "$jobs.http"
    for ends in 18 28; do
      echo "$ends" > "$jobs.exit"
      write_to_teams CONCLUSION="$conclusion"
      the_card_is "$conclusion" develop unknown
    done
    rm "$jobs.exit"
    echo 1 > "$jobs.fails"
    write_to_teams CONCLUSION="$conclusion"
    the_card_is "$conclusion" develop unknown
    # The same list is believed when nothing is wrong.
    write_to_teams CONCLUSION="$conclusion"
    the_card_is "$conclusion" develop success
  done
}

@test "the message goes also when the right list fails to be read again; without the card itself the step is red and sends nothing" {
  # The fake jq fails for the program that holds this text, and passes everything else on to the real one.
  # shellcheck disable=SC2016 # the lines of the fake command keep their $ signs
  printf '%s\n' '#!/usr/bin/env bash' 'if [[ "$*" = *"$JQ_FAILS_FOR"* ]]; then exit 2; fi' "exec $(command -v jq) \"\$@\"" > "$FAKE_DOCKER/bin/jq"
  chmod +x "$FAKE_DOCKER/bin/jq"
  write_to_teams JQ_FAILS_FOR='"Deploy to Render"'
  JQ_FAILS_FOR=nothing the_card_is success develop unknown
  : > "$FAKE_DOCKER/curl-calls"
  JQ_FAILS_FOR=AdaptiveCard run bash "$WRITE_TO_TEAMS"
  assert_failure
  assert_equal "$(curl_calls 'POST ')" 0
}

# shellcheck disable=SC2016 # the name keeps its $ sign and its backquotes
@test "the name of a branch stays one text of the card, whatever it holds" {
  write_to_teams BRANCH='feature/"},{"a":"$(id)`id`\n' EVENT=pull_request CONCLUSION=failure
  the_card_is failure 'feature/"},{"a":"$(id)`id`\n' ''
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

# same_card <number>: Teams got this many messages, and each of them was the whole card of the file card.
same_card() { assert_equal "$(jq -s -c --slurpfile card "$BATS_TEST_TMPDIR/card" 'map(. == $card[0])' "$FAKE_DOCKER/teams.all")" "$(jq -n -c "[range($1) | true]")"; }

@test "the message counts as taken when any try was answered with 200 or 202, and it is not sent again after that" {
  local answers tries
  write_to_teams
  cp "$FAKE_DOCKER/teams" "$BATS_TEST_TMPDIR/card"
  while IFS='|' read -r answers tries; do
    tr ',' '\n' <<< "$answers" > "$FAKE_DOCKER/teams.answers"
    : > "$FAKE_DOCKER/curl-calls"
    : > "$FAKE_DOCKER/teams.all"
    run bash "$WRITE_TO_TEAMS"
    assert_success
    assert_output "Teams took the message about the run 77."
    assert_equal "$answers: $(curl_calls 'POST ')" "$answers: $tries"
    same_card "$tries"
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
  write_to_teams
  cp "$FAKE_DOCKER/teams" "$BATS_TEST_TMPDIR/card"
  while IFS='|' read -r answers tries came said; do
    tr ',' '\n' <<< "$answers" > "$FAKE_DOCKER/teams.answers"
    : > "$FAKE_DOCKER/curl-calls"
    : > "$FAKE_DOCKER/teams.all"
    run bash "$WRITE_TO_TEAMS"
    assert_failure
    words="Teams did not confirm that it took the message, but the message may have come."
    if [[ "$came" = no ]]; then words="Teams could not be reached, and the message has not come."; fi
    assert_output "$words Its answers: $said"
    assert_equal "$answers: $(curl_calls 'POST ')" "$answers: $tries"
    same_card "$tries"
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
none 2|1|no|none (curl 2)
none 4|1|no|none (curl 4)
none 127|1|no|none (curl 127)
000 28,none 126|2|maybe|none (curl 28), none (curl 126)
000 2|1|no|none (curl 2)
000 6,none 2|2|no|none (curl 6), none (curl 2)
000 28,none 2|2|maybe|none (curl 28), none (curl 2)
000 28,000 4|2|maybe|none (curl 28), none (curl 4)
503,none 4|2|maybe|503, none (curl 4)
000 55|1|maybe|none (curl 55)
000 56|1|maybe|none (curl 56)
000 1|1|no|none (curl 1)
000 3|1|no|none (curl 3)
000 60|1|no|none (curl 60)
000 77|1|no|none (curl 77)
000 6,000 3|2|no|none (curl 6), none (curl 3)
000 7,000 60|2|no|none (curl 7), none (curl 60)
000 28,000 3|2|maybe|none (curl 28), none (curl 3)
503,000 60|2|maybe|503, none (curl 60)
000 7,400|2|maybe|none (curl 7), 400
400 18|1|maybe|400
400 28|1|maybe|400
000 6|5|no|none (curl 6), none (curl 6), none (curl 6), none (curl 6), none (curl 6)
000 7|5|no|none (curl 7), none (curl 7), none (curl 7), none (curl 7), none (curl 7)
000 5,000 35|5|no|none (curl 5), none (curl 35), none (curl 35), none (curl 35), none (curl 35)
000 28,000 7|5|maybe|none (curl 28), none (curl 7), none (curl 7), none (curl 7), none (curl 7)
EOT
}

@test "the time limit of the job holds the question to GitHub, the message with its last try, and five minutes more" {
  local limit asking sending try started answers tries seconds
  limit=$(sed -n '/^  write:$/,$ s/^    timeout-minutes: \([0-9][0-9]*\)$/\1/p' "$LOGS_WORKFLOW")
  asking=$(grep -o -E -e '--(retry-)?max-time [0-9]+' "$WRITE_TO_TEAMS" | awk '{ sum += $2 } END { print sum }')
  sending=$(sed -n 's/^send_seconds=\([0-9][0-9]*\)$/\1/p' "$WRITE_TO_TEAMS")
  try=$(sed -n 's/^try_seconds=\([0-9][0-9]*\)$/\1/p' "$WRITE_TO_TEAMS")
  assert_regex "$limit $asking $sending $try" '^[0-9]+ [0-9]+ [0-9]+ [0-9]+$'
  assert [ $((limit * 60)) -ge $((asking + sending + try + 300)) ]
  # A try begins 120 seconds after the first one at the latest, the pause before it included, so the sending takes 150 seconds at most.
  while IFS='|' read -r answers tries seconds; do
    tr ',' '\n' <<< "$answers" > "$FAKE_DOCKER/teams.answers"
    : > "$FAKE_DOCKER/curl-calls"
    started=$(cat "$FAKE_DOCKER/clock")
    run bash "$WRITE_TO_TEAMS"
    assert_failure
    assert_equal "$answers: $(curl_calls 'POST ') $(($(cat "$FAKE_DOCKER/clock") - started))" "$answers: $tries $seconds"
    assert [ "$seconds" -le $((sending + try)) ]
  done << 'EOT'
000 28|3|120
000 28,000 28,503,503,000 28|5|150
000 28,000 28,503 0 1,503,000 28|4|106
000 28,000 28,503 0 14,503,000 28|4|119
EOT
}

@test "a pause that ends late does not move the last try beyond its time, and one that ends in time does" {
  local pause late tries answers
  # The pause that ends late, by how many seconds, and the number of the tries. The fifth try would begin 120 seconds after the first one.
  while read -r pause late tries; do
    printf '%s\n' '000 28' '000 28' 503 503 "$([[ "$late" -eq 0 ]] && echo '000 28' || echo 202)" > "$FAKE_DOCKER/teams.answers"
    : > "$FAKE_DOCKER/curl-calls"
    : > "$FAKE_DOCKER/sleeps"
    use_fake_curl
    # shellcheck disable=SC2016 # the line of the hook keeps its $ signs
    printf 'if [[ "$(grep -c "" "$FAKE_DOCKER/sleeps")" -eq %s ]]; then echo $(($(cat "$FAKE_DOCKER/clock") + %s)) > "$FAKE_DOCKER/clock"; fi\n' "$pause" "$late" >> "$FAKE_DOCKER/sleep-hook"
    run bash "$WRITE_TO_TEAMS"
    assert_failure
    answers='none (curl 28), none (curl 28), 503, 503'
    if [[ "$tries" -eq 5 ]]; then answers="$answers, none (curl 28)"; fi
    assert_output "Teams did not confirm that it took the message, but the message may have come. Its answers: $answers"
    assert_equal "$pause $late: $(curl_calls 'POST ')" "$pause $late: $tries"
  done << 'EOT'
4 0 5
4 1 4
4 5 4
1 1 4
2 5 4
EOT
}

@test "a clock that fails before a pause or after it ends the tries: nobody knows whether there is time for one more" {
  local number pauses
  # The calls of date: the end of the time, then one before each pause and one after it. The last answer would be a success.
  while read -r number pauses; do
    printf '%s\n' '000 28' '000 28' 503 503 202 > "$FAKE_DOCKER/teams.answers"
    : > "$FAKE_DOCKER/curl-calls"
    : > "$FAKE_DOCKER/sleeps"
    run_failing date "$number" '*' "$WRITE_TO_TEAMS"
    assert_failure 1
    assert_output "Teams did not confirm that it took the message, but the message may have come. Its answers: none (curl 28), none (curl 28), 503, 503"
    assert_equal "$number: $(curl_calls 'POST ') $(pauses)" "$number: 4 $pauses"
  done << 'CALLS'
8 3
9 4
CALLS
}

@test "a command that fails without a word before the message is sent is named, and nothing is sent" {
  local command
  for command in mktemp date; do
    run_failing "$command" 1 '*' "$WRITE_TO_TEAMS"
    assert_named write-to-teams.sh
  done
  run_failing jq 1 '-n*' "$WRITE_TO_TEAMS"
  assert_named write-to-teams.sh
  assert_equal "$(curl_calls 'POST ')" 0
}

@test "the fake curl fails the test when an option has a wrong value, a header is cut in two, something is given twice or the page of the jobs has no size" {
  local curl="$FAKE_DOCKER/bin/curl" jobs="https://api.github.com/repos/$GITHUB_REPOSITORY/actions/runs/77/attempts/2/jobs"
  local right=(--silent --retry 3 --retry-delay 5 --max-time 20 --header 'Content-Type: application/json' --output "$BATS_TEST_TMPDIR/list")
  run "$curl" "${right[@]}" "$jobs?per_page=100"
  assert_success
  refused_by_curl() {
    run "$curl" "$@"
    assert_failure 2
    assert_output --partial "fake curl: "
    assert [ -s "$FAKE_DOCKER/unexpected" ]
    : > "$FAKE_DOCKER/unexpected"
  }
  refused_by_curl "${right[@]}" "$jobs"
  refused_by_curl "${right[@]}" "$jobs?per_page=10"
  refused_by_curl "${right[@]/#5/5s}" "$jobs?per_page=100"
  refused_by_curl --retry-delay --max-time 20 "$jobs?per_page=100"
  # shellcheck disable=SC2068 # without the quotes the header becomes two values, which is the mistake
  refused_by_curl ${right[@]} "$jobs?per_page=100"
  refused_by_curl "${right[@]}" --header 'Content-Type:' "$jobs?per_page=100"
  refused_by_curl "${right[@]}" "$jobs?per_page=100" "$jobs?per_page=100"
  refused_by_curl "${right[@]}" --unknown "$jobs?per_page=100"
  # The real curl would send both texts one after the other, take the last of two limits and send a header twice.
  refused_by_curl --data-binary '{}' --data-binary '{}' "$TEAMS_WEBHOOK_URL"
  refused_by_curl --data '{}' --data-binary '{}' "$TEAMS_WEBHOOK_URL"
  refused_by_curl --data-binary '{}' --data '{}' "$TEAMS_WEBHOOK_URL"
  refused_by_curl "${right[@]}" --max-time 20 "$jobs?per_page=100"
  refused_by_curl "${right[@]}" --header 'content-type: text/plain' "$jobs?per_page=100"
  run "$curl" "${right[@]}" --header 'Authorization: Bearer key' "$jobs?per_page=100"
  assert_success
}

@test "the questions to GitHub and to Teams have a limit and stay on HTTPS, and the key of GitHub goes to GitHub only" {
  write_to_teams
  assert_equal "$(grep -c -e '^--proto =https .*--fail --max-time 20 --retry 3 .*--retry-max-time 60 --header Authorization: Bearer key-of-github .*api.github.com' "$FAKE_DOCKER/curl-arguments")" 1
  assert_equal "$(grep -c -e '^--proto =https --globoff .*--max-time 30 .*--header Content-Type: application/json .*teams.example.test' "$FAKE_DOCKER/curl-arguments")" 1
  assert_equal "$(grep 'teams.example.test' "$FAKE_DOCKER/curl-arguments" | grep -c -e key-of-github -e --location -e --retry)" 0
}
