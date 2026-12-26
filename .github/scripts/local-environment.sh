#!/usr/bin/env bash
# Starts the database and the server of docker-compose.yml with an image that is already on the machine and with passwords made for this run, waits
# until the server says that it, the database and the folder of the files work, asks it for the languages and removes the set.
# Run from the root of the repository. Tested by the job Pipeline steps: .github/tests/local-environment.bats.
set -euo pipefail

wait_seconds=180
pause=3
ask_seconds=10

export ILP_SERVER_PORT="${ILP_SERVER_PORT:-8080}"
address="http://127.0.0.1:$ILP_SERVER_PORT"
# On the computer of a developer there is no step output.
GITHUB_OUTPUT="${GITHUB_OUTPUT:-/dev/null}"

# because <reason>: the summary of the run names it.
because() { echo "why=$1" >> "$GITHUB_OUTPUT"; }

# stop <reason> [<what only the log says>]: every failure before the removal ends here.
stop() {
  echo "$1${2:-}"
  because "$1"
  exit 1
}
# Also one that the check does not look for: a command can fail without a word.
trap 'stop "A command of local-environment.sh failed, in the line $LINENO" ": $BASH_COMMAND"' ERR

for tool in curl jq openssl; do
  if ! command -v "$tool" > /dev/null; then stop "The program $tool is needed for this check; nothing is started."; fi
done
# A name for this run alone: the last step erases the data, and neither the data of a developer nor another run may lie under it.
COMPOSE_PROJECT_NAME="ilp-check-$(openssl rand -hex 6)"
export COMPOSE_PROJECT_NAME
# Always this Compose file: a variable of the computer could name another one, and the last step would erase its data. The file .env of a
# developer is not read: the check tries the image and the examples that its caller sets.
export COMPOSE_DISABLE_ENV_FILE=true
unset COMPOSE_ENV_FILES COMPOSE_PROFILES
set_of_services() { docker compose --file docker-compose.yml "$@"; }
echo "The image of the server: ${ILP_SERVER_IMAGE:-the one that docker-compose.yml names}."

# finish: shows the logs after a failure of the check and removes the set with its data, however the script ends.
finish() {
  local status=$?
  trap - EXIT
  if [[ "$status" -ne 0 ]]; then
    set_of_services ps --all || true
    set_of_services logs --no-color || true
  fi
  if set_of_services down --volumes; then
    echo "removed=true" >> "$GITHUB_OUTPUT"
  else
    echo "The removal of the set $COMPOSE_PROJECT_NAME is not confirmed."
    echo "removed=false" >> "$GITHUB_OUTPUT"
    if [[ "$status" -eq 0 ]]; then because "The removal of the set is not confirmed."; fi
    status=1
  fi
  exit "$status"
}

# ask <path> <seconds>: prints the answer of the server; fails when curl fails or the HTTP code is not 200, and says which.
# Bash drops a zero byte without a word, so tr puts another sign in its place and a damaged answer stays different from a right one.
ask() {
  local out code
  if ! out=$(curl --silent --max-time "$2" --write-out '\n%{http_code}' "$address$1" | tr '\000' '\001'); then
    echo "No whole answer from $1." >&2
    return 1
  fi
  code=${out##*$'\n'}
  if [[ "$code" != 200 ]]; then
    echo "The answer of $1 has the HTTP code $code: ${out%$'\n'*}" >&2
    return 1
  fi
  printf '%s\n' "${out%$'\n'*}"
}

# healthy: the general health counts the database and the folder of the files, the readiness counts neither. A question gets the time
# left at most.
healthy() {
  local body now left
  now=$(date +%s) || return 1
  left=$((deadline - now))
  if ((left <= 0)); then return 1; fi
  body=$(ask /actuator/health $((left < ask_seconds ? left : ask_seconds)) 2> /dev/null) || return 1
  jq -e -s 'length == 1 and (.[0] | type == "object" and .status == "UP")' <<< "$body" > /dev/null 2>&1
}

# A password of this run is of no use after it; it is hidden in the log of GitHub all the same. A terminal would print the command.
for name in ILP_DB_ADMIN_PASSWORD LIQUIBASE_COMMAND_PASSWORD ILP_APP_PASSWORD; do
  password=$(openssl rand -hex 24)
  if [[ "${GITHUB_ACTIONS:-}" = true ]]; then echo "::add-mask::$password"; fi
  export "$name=$password"
done

trap finish EXIT
# No image is downloaded in place of a missing one; the site is left out, because it is built from another repository with a check of its own.
if ! set_of_services up --detach --pull never database server; then stop "The database and the server did not start."; fi
start=$(date +%s)
deadline=$((start + wait_seconds))
until healthy; do
  # The time on a line of its own: when date fails inside the calculation, Bash leaves the loop and goes on as if the server were healthy.
  now=$(date +%s)
  left=$((deadline - now))
  if ((left <= 0)); then
    echo "The last answer of the server:"
    ask /actuator/health "$ask_seconds" || true
    stop "The server did not become healthy within $wait_seconds seconds."
  fi
  sleep $((left < pause ? left : pause))
done
now=$(date +%s)
waited=$((now - start))
# A question that curl started late can still end after the time: such an answer does not count.
if ((waited > wait_seconds)); then stop "The server was healthy only after $waited s, later than $wait_seconds seconds: the answer does not count."; fi
echo "The server is healthy after $waited s."
echo "waited=$waited" >> "$GITHUB_OUTPUT"

# The search reads the log from this file; a server that cannot write there goes on without a word. The answer is a word and not a code: a
# command that could not run at all has a code too. The path starts from the home folder of the server: Git Bash rewrites one that starts with /.
log=$(set_of_services exec -T server sh -c 'if test -f logs/server.log && test -s logs/server.log; then echo written; else echo missing; fi') || log=""
if [[ "$log" = missing ]]; then stop "The server has written no log into logs/server.log, so the search would find nothing."; fi
if [[ "$log" != written ]]; then stop "Whether the server writes its log into logs/server.log could not be found out."; fi

# The languages lie in the database: a right answer shows that the migrations ran and that the application reads what they wrote.
# A migration that adds a language changes this list too.
body=$(ask /api/v1/languages "$ask_seconds") || stop "The server gave no right answer to /api/v1/languages."
expected='[{"code": "en", "name": "English"}, {"code": "ru", "name": "Russian"}]'
if ! jq -e -s --argjson expected "$expected" 'length == 1 and .[0] == $expected' <<< "$body" > /dev/null; then
  stop "The answer of /api/v1/languages is not the list of the languages that the migrations write" ": $body"
fi
languages=$(jq length <<< "$body")
echo "/api/v1/languages names $languages languages."
echo "languages=$languages" >> "$GITHUB_OUTPUT"
