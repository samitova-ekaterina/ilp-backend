#!/usr/bin/env bash
# Writes about a finished run to Teams: about a red run of any branch, and about every run of develop and main after a push or a start by hand.
# A pull request from develop to main is a run of its own kind and not a run of develop.
# A message can come twice when Teams took it but its answer was lost: a try that was not answered in time is repeated. Tested by the job Pipeline steps: .github/tests/teams-message.bats.
set -euo pipefail
# A command can fail without a word; its text goes to the log as it stands here, without the values.
trap 'echo "A command of write-to-teams.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR
# shellcheck source-path=SCRIPTDIR source=job-list.sh
source "$(dirname "$0")/job-list.sh"

# RUN, ATTEMPT, EVENT, BRANCH, COMMIT, CONCLUSION and RUN_URL: the finished run; GITHUB_KEY: the key of this run, which only reads.
# DEPLOYS: false when the runs of the repository deploy nothing, as those of ilp-frontend; then the message does not speak of a deployment.
# TEAMS_WEBHOOK_URL: the address that takes the messages. It is a secret and is never printed, also not in an error of curl.
CONCLUSION="${CONCLUSION:-unknown}"
main_branch=false
if [[ "$BRANCH" = develop || "$BRANCH" = main ]] && [[ "$EVENT" = push || "$EVENT" = workflow_dispatch ]]; then main_branch=true; fi
case "$CONCLUSION" in
  failure | timed_out | startup_failure) red=true ;;
  *) red=false ;;
esac
if [[ "$main_branch" = false && "$red" = false ]]; then
  echo "The run ended with $CONCLUSION and does not belong to develop or main: no message is needed."
  exit 0
fi
if [[ -z "${TEAMS_WEBHOOK_URL:-}" ]]; then
  echo "The messages to Teams are not set up: the secret TEAMS_WEBHOOK_URL of the environment logs is empty. No message is sent."
  exit 0
fi
if [[ ! "$TEAMS_WEBHOOK_URL" =~ ^https://[^[:space:]]+$ ]]; then
  echo "The secret TEAMS_WEBHOOK_URL is not one address that begins with https://. No message is sent."
  exit 1
fi
work=$(mktemp -d)
trap 'rm -rf "$work" || true' EXIT

# The outcome of the job Deploy to Render. Without the list of the jobs the message still goes, and says that the outcome is not known.
deployment=""
if [[ "$main_branch" = true && "${DEPLOYS:-true}" != false ]]; then
  deployment=unknown
  # --fail lets a redirect through, so the code is compared too. GitHub lists a skipped job as well: when the job is missing, its outcome
  # is not known, except in a run that could not start and has no jobs at all.
  if code=$(curl --proto '=https' --silent --show-error --fail --max-time 20 --retry 3 --retry-delay 5 --retry-max-time 60 \
    --header "Authorization: Bearer $GITHUB_KEY" --write-out '%{http_code}' --output "$work/jobs.json" \
    "https://api.github.com/repos/$GITHUB_REPOSITORY/actions/runs/$RUN/attempts/$ATTEMPT/jobs?per_page=100") && [[ "$code" = 200 ]]; then
    if is_list_of_the_run "$work/jobs.json"; then
      deployment=$(jq -r --arg conclusion "$CONCLUSION" '
        (if .jobs == [] and $conclusion == "startup_failure" then ["skipped"]
          else [.jobs[] | select(.name == "Deploy to Render") | .conclusion] end)
        | if length == 1 then .[0] // "unknown" else "unknown" end' "$work/jobs.json") || deployment=unknown
    fi
  fi
  if [[ "$deployment" = skipped ]]; then deployment="no deployment"; fi
fi

# The name of the branch is a text of someone else: jq puts it into the card as data.
jq -n --arg repository "$GITHUB_REPOSITORY" --arg branch "$BRANCH" --arg commit "${COMMIT:0:7}" --arg conclusion "$CONCLUSION" \
  --arg red "$red" --arg deployment "$deployment" --arg url "$RUN_URL" '
  ($conclusion | gsub("_"; " ")) as $outcome
  | {type: "message", attachments: [{contentType: "application/vnd.microsoft.card.adaptive", contentUrl: null, content: {
      "$schema": "https://adaptivecards.io/schemas/adaptive-card.json", type: "AdaptiveCard", version: "1.4",
      body: [
        {type: "TextBlock", size: "Medium", weight: "Bolder", wrap: true, text: "Pipeline: \($outcome)",
          color: (if $conclusion == "success" then "Good" elif $red == "true" then "Attention" else "Warning" end)},
        {type: "FactSet", facts: ([
          {title: "Repository", value: $repository}, {title: "Branch", value: $branch}, {title: "Commit", value: $commit}, {title: "Outcome", value: $outcome}]
          + if $deployment == "" then [] else [{title: "Deployment", value: ($deployment | gsub("_"; " "))}] end)}],
      actions: [{type: "Action.OpenUrl", title: "Open the run", url: $url}]}}]}' > "$work/message"

# 200 and 202 mean that the message is taken, not that it is shown, also when the rest of such an answer breaks off. curl itself does not try
# again: it would tell only the last answer, and a message that was taken would be sent once more and then called refused.
send_seconds=120
try_seconds=30
pause=15
start=$(date +%s)
deadline=$((start + send_seconds))
# time_for <seconds>: succeeds when a try that starts so many seconds from now is not too late; a clock that cannot be read leaves no time for one.
time_for() {
  local now
  now=$(date +%s) || return 1
  ((now + $1 <= deadline))
}
answers=""
# reached: Teams may have got one of the tries.
reached=false
for ((try = 1; ; try++)); do
  failure=0
  code=$(curl --proto '=https' --globoff --silent --max-time "$try_seconds" --output "$work/answer" --write-out '%{http_code}' \
    --header 'Content-Type: application/json' --data-binary "@$work/message" "$TEAMS_WEBHOOK_URL") || failure=$?
  answer="$code"
  # 000 is the code of curl for no answer; its own number says why.
  if [[ -z "$code" || "$code" = 000 ]]; then answer="none (curl $failure)"; fi
  answers="$answers${answers:+, }$answer"
  case "$code" in
    200 | 202)
      echo "Teams took the message about the run $RUN."
      exit 0
      ;;
    408 | 429 | 500 | 502 | 503 | 504) reached=true ;;
    000 | '')
      # The message has not left: no address found, no connection, no agreement on HTTPS (tried again), or a curl that does not start or does not
      # take the address, a certificate that is not trusted (of no use to try again). After a timeout it is not known, and after anything else it may have come.
      case "$failure" in
        5 | 6 | 7 | 35) ;;
        1 | 2 | 3 | 4 | 60 | 77 | 126 | 127) break ;;
        28) reached=true ;;
        *) reached=true; break ;;
      esac
      ;;
    *) reached=true; break ;;
  esac
  if ((try >= 5)) || ! time_for "$pause"; then break; fi
  sleep "$pause"
  # On a busy machine the pause can end late.
  if ! time_for 0; then break; fi
done
if [[ "$reached" = true ]]; then
  echo "Teams did not confirm that it took the message, but the message may have come. Its answers: $answers"
else
  echo "Teams could not be reached, and the message has not come. Its answers: $answers"
fi
exit 1
