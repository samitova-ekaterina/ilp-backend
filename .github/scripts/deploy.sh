#!/usr/bin/env bash
# Deploys the chosen image on Render by its checksum and waits for the new version: /actuator/info must name the commit
# and the readiness check must answer UP, asked every 30 seconds for up to 20 minutes after Render accepts the request.
# A service that already runs the commit is not deployed again. Writes how it went to the step output. Tested by the job
# Pipeline steps: .github/tests/deploy.bats.
set -eu

# COMMIT and ADDRESS: picked by .github/scripts/choose-image.sh; SERVICE: the address of the server; DEPLOY_HOOK: the secret.
commit="${COMMIT:-}"
address="${ADDRESS:-}"
wait_seconds=1200
pause=30
# A try of the request to Render waits a minute at most; no retry starts later than five minutes after the first try.
try_seconds=60
retry_seconds=300

# commit_of_service: prints the commit that /actuator/info names, or nothing when the service gives no clear answer.
commit_of_service() {
  curl --silent --max-time 20 "$SERVICE/actuator/info" | jq -r '.build.commit // empty' 2> /dev/null || true
}

# ready: succeeds when the service names the chosen commit and its readiness check answers UP.
ready() {
  [[ "$(commit_of_service)" = "$commit" ]] || return 1
  [[ "$(curl --silent --max-time 20 "$SERVICE/actuator/health/readiness" | jq -r '.status // empty' 2> /dev/null || true)" = UP ]]
}

if [[ ! "$commit" =~ ^[0-9a-f]{40}$ || ! "$address" =~ ^"$IMAGE"@sha256:[0-9a-f]{64}$ ]]; then
  echo "The step got no image to deploy; nothing is deployed."
  exit 1
fi
# A rerun, or a late run of an older commit, finds the service on the chosen commit already: Render is not asked again.
if [[ "$(commit_of_service)" = "$commit" ]]; then
  echo "The service already runs the commit $commit; Render is not asked to deploy it again."
  echo "deploy=already" >> "$GITHUB_OUTPUT"
else
  # The deploy address holds a key: it is checked by its form and never printed.
  form='^https://api\.render\.com/deploy/srv-[a-z0-9]+\?key=[^&[:space:]]+$'
  if [[ ! "${DEPLOY_HOOK:-}" =~ $form ]]; then
    echo "The secret RENDER_DEPLOY_HOOK is missing or is not a deploy address of Render; nothing is deployed."
    exit 1
  fi
  encoded=$(jq -rn --arg value "$address" '$value | @uri')
  # curl retries 408, 429, 500, 502, 503, 504, a timeout and a refused connection, no try after 5 minutes: a repeat does no harm.
  status=0
  answer=$(curl --silent --show-error --fail --max-time "$try_seconds" --retry 3 --retry-delay 30 \
    --retry-max-time "$retry_seconds" --retry-connrefused --data '' "$DEPLOY_HOOK&imgURL=$encoded") || status=$?
  if [[ "$status" -ne 0 ]]; then
    echo "Render did not confirm the deployment (curl exit code $status); whether a deployment started is not known."
    echo "deploy=unconfirmed" >> "$GITHUB_OUTPUT"
    exit 1
  fi
  # Only a number of the form that Render gives goes to the log and the summary.
  id=$(jq -r '.deploy.id // empty' <<< "$answer" 2> /dev/null || true)
  if [[ ! "$id" =~ ^dep-[a-z0-9]+$ ]]; then
    id=""
  fi
  echo "Render accepted the deployment of $address${id:+ as $id}."
  echo "deploy=requested" >> "$GITHUB_OUTPUT"
  if [[ -n "$id" ]]; then
    echo "id=$id" >> "$GITHUB_OUTPUT"
  fi
fi

# The 20 minutes count from the accepted request, or from the check that found the commit running: retries do not shorten them.
start=$(date +%s)
deadline=$((start + wait_seconds))
until ready; do
  if (($(date +%s) + pause > deadline)); then
    echo "The new version did not answer within 20 minutes; when it does not start, Render keeps the version before."
    exit 1
  fi
  sleep "$pause"
done
waited=$(($(date +%s) - start))
echo "The new version answers after $waited s: /actuator/info names $commit and the readiness check answers UP."
echo "waited=$waited" >> "$GITHUB_OUTPUT"
# The overall health is reported, not judged: from step 4 on it holds the check of the file storage, which must not stop a deployment.
health=$(curl --silent --max-time 20 "$SERVICE/actuator/health" | jq -r '.status // empty' 2> /dev/null || true)
if [[ ! "$health" =~ ^[A-Z_]+$ ]]; then
  health=""
fi
echo "The overall health of the server: ${health:-not read}."
echo "health=${health:-unknown}" >> "$GITHUB_OUTPUT"
