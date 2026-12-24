#!/usr/bin/env bash
# Writes about a finished run to Teams: about a red run of any branch, and about every run of develop and main after a push or a start by hand.
# A pull request from develop to main is a run of its own kind and not a run of develop.
# A message can come twice when Teams took it but its answer was lost. Tested by the job Pipeline steps: .github/tests/teams-message.bats.
set -euo pipefail

# RUN, ATTEMPT, EVENT, BRANCH, COMMIT, CONCLUSION and RUN_URL: the finished run; GITHUB_KEY: the key of this run, which only reads.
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
trap 'rm -rf "$work"' EXIT

# The outcome of the job Deploy to Render. Without the list of the jobs the message still goes, and says that the outcome is not known.
deployment=""
if [[ "$main_branch" = true ]]; then
  deployment=unknown
  # --fail lets a redirect through, so the code is compared too. GitHub lists a skipped job as well: when the job is missing, its outcome
  # is not known, except in a run that could not start and has no jobs at all.
  if code=$(curl --proto '=https' --silent --show-error --fail --max-time 20 --retry 3 --retry-delay 5 --retry-max-time 60 \
    --header "Authorization: Bearer $GITHUB_KEY" --write-out '%{http_code}' --output "$work/jobs.json" \
    "https://api.github.com/repos/$GITHUB_REPOSITORY/actions/runs/$RUN/attempts/$ATTEMPT/jobs?per_page=100") && [[ "$code" = 200 ]]; then
    deployment=$(jq -r -s --arg run "$RUN" --arg conclusion "$CONCLUSION" 'if length == 1 and (.[0].jobs | type) == "array" and .[0].total_count == (.[0].jobs | length)
        and all(.[0].jobs[]; (.run_id | tostring) == $run)
      then .[0].jobs else [null] end
      | if . == [] and $conclusion == "startup_failure" then ["skipped"] else map(select(.name == "Deploy to Render") | .conclusion) end
      | if length == 1 and (.[0] | IN("success", "failure", "cancelled", "skipped", "timed_out")) then .[0]
        else "unknown" end' "$work/jobs.json") || deployment=unknown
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

# 200 and 202 mean that the message is taken, not that it is shown; the rest of such an answer is not needed. curl tries again after 408, 429,
# 500, 502, 503, 504, a timeout and a refused connection. 000 is the code of curl for no answer.
code=$(curl --proto '=https' --globoff --silent --max-time 30 --retry 4 --retry-delay 15 --retry-max-time 120 --retry-connrefused \
  --output "$work/answer" --write-out '%{http_code}' --header 'Content-Type: application/json' --data-binary "@$work/message" "$TEAMS_WEBHOOK_URL") || true
case "$code" in
  200 | 202) echo "Teams took the message about the run $RUN." ;;
  000 | '')
    echo "Teams did not answer. The message may have come all the same."
    exit 1
    ;;
  *)
    echo "Teams did not take the message. The code of the answer: $code"
    exit 1
    ;;
esac
