#!/usr/bin/env bash
# Deploys the chosen image on Render by its checksum and waits for the new version: /actuator/info must name the commit
# and the readiness check must answer UP, asked every 30 seconds for up to 20 minutes after Render accepts the request.
# A service that already runs the commit is not deployed again, except by a return. Writes how it went to the step output. Tested by the job
# Pipeline steps: .github/tests/deploy.bats.
set -euo pipefail
# A command can fail without a word; its text goes to the log as it stands here, without the values.
trap 'echo "A command of deploy.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR

# COMMIT and ADDRESS: picked by choose-image.sh or earlier-image.sh; SERVICE: the address of the server; DEPLOY_HOOK: the secret.
commit="${COMMIT:-}"
address="${ADDRESS:-}"
wait_seconds=1200
pause=30
# A question to the server waits 20 seconds at most, and no longer than what is left of the 20 minutes.
ask_seconds=20
# A try of the request to Render waits a minute at most; no retry starts later than five minutes after the first try.
try_seconds=60
retry_seconds=300

# one_object: succeeds when the text on its input is exactly one JSON object, with nothing before or after it.
one_object() { jq -e -s 'length == 1 and (.[0] | type == "object")' > /dev/null 2>&1; }

# json_of <path> <seconds> <HTTP codes>: the answer only if curl succeeds, the code is one of those given and it is one JSON object.
# Bash drops a zero byte without a word, so tr puts another sign in its place and a damaged answer stays different from a right one.
json_of() {
  local out code body
  out=$(curl --silent --max-time "$2" --write-out '\n%{http_code}' "$SERVICE$1" | tr '\000' '\001') || return 1
  code=${out##*$'\n'}
  body=${out%$'\n'*}
  [[ " $3 " == *" $code "* ]] || return 1
  one_object <<< "$body" || return 1
  printf '%s' "$body"
}

# A text of an answer is judged inside jq: Bash would drop a zero byte written as \u0000 and a line break at the end of the text.

# names_commit <seconds>: succeeds when /actuator/info names the chosen commit; no clear answer is a no.
names_commit() {
  local body
  body=$(json_of /actuator/info "$1" 200) || return 1
  jq -e --arg commit "$commit" '.build | objects | .commit == $commit' <<< "$body" > /dev/null
}

# seconds_left: how long the next question may take, 20 seconds at most and no more than the time left; fails when none is left.
seconds_left() {
  local now left
  now=$(date +%s) || return 1
  left=$((deadline - now))
  ((left > 0)) || return 1
  echo $((left < ask_seconds ? left : ask_seconds))
}

# ready: succeeds when the server names the chosen commit and its readiness check answers UP; each question gets the time left.
ready() {
  local seconds body
  seconds=$(seconds_left) || return 1
  names_commit "$seconds" || return 1
  seconds=$(seconds_left) || return 1
  body=$(json_of /actuator/health/readiness "$seconds" 200) || return 1
  jq -e '.status == "UP"' <<< "$body" > /dev/null
}

if [[ ! "$commit" =~ ^[0-9a-f]{40}$ || ! "$address" =~ ^"$IMAGE"@sha256:[0-9a-f]{64}$ ]]; then
  echo "The step got no image to deploy; nothing is deployed."
  exit 1
fi
# A rerun, or a late run of an older commit, finds the service on the chosen commit already: Render is not asked again. A return sets
# ASK_ALWAYS: a deployment that Render accepted before can still be under way, and Render ends with the last one that it was asked for.
if [[ "${ASK_ALWAYS:-}" != true ]] && names_commit "$ask_seconds"; then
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
    --retry-max-time "$retry_seconds" --retry-connrefused --write-out '\n%{http_code}' --data '' "$DEPLOY_HOOK&imgURL=$encoded" | tr '\000' '\001') || status=$?
  # curl calls an answer below 400 a success, also a redirect, which it does not follow here.
  code=${answer##*$'\n'}
  answer=${answer%$'\n'*}
  if [[ "$status" -ne 0 || ! "$code" =~ ^2[0-9][0-9]$ ]]; then
    echo "Render did not confirm the deployment (curl exit code $status, HTTP code ${code:-unknown}); whether a deployment started is not known."
    echo "deploy=unconfirmed" >> "$GITHUB_OUTPUT"
    exit 1
  fi
  # Render has the request from here on, also when the reading of its number fails below.
  echo "deploy=requested" >> "$GITHUB_OUTPUT"
  # Only a number of the form that Render gives, from an answer that is one JSON object, goes to the log and the summary.
  id=""
  if one_object <<< "$answer"; then
    id=$(jq -r '.deploy | objects | .id | strings | select(test("\\Adep-[a-z0-9]+\\z"))' <<< "$answer")
  fi
  echo "Render accepted the deployment of $address${id:+ as $id}."
  if [[ -n "$id" ]]; then
    echo "id=$id" >> "$GITHUB_OUTPUT"
  fi
fi

# The 20 minutes count from the accepted request, or from the check that found the commit running: retries do not shorten them.
start=$(date +%s)
deadline=$((start + wait_seconds))
# Each question gets the time left at most, and the last pause ends with the 20 minutes; a late start of curl is checked below.
until ready; do
  # The time on a line of its own: when date fails inside the calculation, Bash leaves the loop and goes on as if the version had answered.
  now=$(date +%s)
  left=$((deadline - now))
  if ((left <= 0)); then
    echo "The new version did not answer within 20 minutes; when it does not start, Render keeps the version before."
    # The summary names the 20 minutes only by this word: a command that failed ends the step early too.
    echo "late=true" >> "$GITHUB_OUTPUT"
    exit 1
  fi
  sleep $((left < pause ? left : pause))
done
now=$(date +%s)
waited=$((now - start))
# A question that curl started late can still end after the 20 minutes: such an answer does not count.
if ((waited > wait_seconds)); then
  echo "The new version answered only after $waited s, later than 20 minutes: the answer does not count, and the tag develop stays."
  echo "late=true" >> "$GITHUB_OUTPUT"
  exit 1
fi
echo "The new version answers after $waited s: /actuator/info names $commit and the readiness check answers UP."
echo "waited=$waited" >> "$GITHUB_OUTPUT"
# The overall health is reported, not judged (from step 4 on it holds the file storage); its answer 503 with DOWN counts too.
health=""
if body=$(json_of /actuator/health "$ask_seconds" "200 503"); then
  health=$(jq -r '.status | strings | select(test("\\A[A-Z_]+\\z"))' <<< "$body")
fi
echo "The overall health of the server: ${health:-not read}."
echo "health=${health:-unknown}" >> "$GITHUB_OUTPUT"
