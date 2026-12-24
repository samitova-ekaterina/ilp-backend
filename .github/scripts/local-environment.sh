#!/usr/bin/env bash
# Starts the set of docker-compose.yml with an image that is already on the machine and with passwords made for this run, waits
# until the server says that it, the database and the folder of the files work, asks it for the languages and removes the set.
# Run from the root of the repository. Tested by the job Pipeline steps: .github/tests/local-environment.bats.
set -eu

wait_seconds=180
pause=3
ask_seconds=10

# Always this name: the last step erases the data, and the data of a developer lies under the name ilp.
export COMPOSE_PROJECT_NAME=ilp-check
export ILP_SERVER_PORT="${ILP_SERVER_PORT:-8080}"
address="http://127.0.0.1:$ILP_SERVER_PORT"
# On the computer of a developer there is no step output.
GITHUB_OUTPUT="${GITHUB_OUTPUT:-/dev/null}"
for tool in curl jq openssl; do
  if ! command -v "$tool" > /dev/null; then
    echo "The program $tool is needed for this check; nothing is started."
    exit 1
  fi
done

# finish: shows the logs after a failure and removes the set with its data, however the script ends.
finish() {
  local status=$?
  trap - EXIT
  if [[ "$status" -ne 0 ]]; then
    docker compose ps --all || true
    docker compose logs --no-color || true
  fi
  if docker compose down --volumes; then
    echo "removed=true" >> "$GITHUB_OUTPUT"
  else
    echo "The set was not removed."
    status=1
  fi
  exit "$status"
}

# ask <path>: prints the answer of the server; fails when curl fails or the HTTP code is not 200, and says which.
ask() {
  local out code
  if ! out=$(curl --silent --max-time "$ask_seconds" --write-out '\n%{http_code}' "$address$1"); then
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

# healthy: the general health counts the database and the folder of the files, the readiness counts neither.
healthy() {
  local body
  body=$(ask /actuator/health 2> /dev/null) || return 1
  jq -e -s 'length == 1 and (.[0] | type == "object" and .status == "UP")' <<< "$body" > /dev/null 2>&1
}

# A password of this run is of no use after it; it is hidden in the log all the same.
for name in ILP_DB_ADMIN_PASSWORD LIQUIBASE_COMMAND_PASSWORD ILP_APP_PASSWORD; do
  password=$(openssl rand -hex 24)
  echo "::add-mask::$password"
  export "$name=$password"
done

trap finish EXIT
# Without a download: an image that is missing on the machine must not be replaced by one from the registry.
if ! docker compose up --detach --pull never; then
  echo "The database and the server did not start."
  exit 1
fi
start=$(date +%s)
until healthy; do
  if (($(date +%s) - start >= wait_seconds)); then
    echo "The server did not become healthy within $wait_seconds seconds. Its last answer:"
    ask /actuator/health || true
    exit 1
  fi
  sleep "$pause"
done
waited=$(($(date +%s) - start))
echo "The server is healthy after $waited s."
echo "waited=$waited" >> "$GITHUB_OUTPUT"

# The languages lie in the database: a right answer shows that the migrations ran and that the application reads what they wrote.
body=$(ask /api/v1/languages) || exit 1
rule='length == 1 and (.[0] | type == "array" and any(.[]; .code == "en")
  and all(.[]; (.code | type == "string" and test("^[a-z]{2}$")) and (.name | type == "string" and length > 0)))'
if ! jq -e -s "$rule" <<< "$body" > /dev/null; then
  echo "The answer of /api/v1/languages is not a list of languages with English in it: $body"
  exit 1
fi
languages=$(jq length <<< "$body")
echo "/api/v1/languages names $languages languages."
echo "languages=$languages" >> "$GITHUB_OUTPUT"
