#!/usr/bin/env bats
# The Compose file as the real docker compose reads it, with the sample of the settings; no container is started.

setup() {
  load helpers
  root="$BATS_TEST_DIRNAME/../.."
  sample="$root/.env.example"
  forget_compose_settings
}

# compose <file of the settings> <argument>...: the real docker compose with the file under test.
compose() {
  local settings="$1"
  shift
  docker compose --file "$COMPOSE" --env-file "$settings" "$@"
}

# value <jq filter>: a value of the whole set with the settings of the sample.
value() { compose "$sample" config --format json | jq -c "$1"; }

@test "a password that is missing or empty stops Compose, which names it" {
  local name settings="$BATS_TEST_TMPDIR/settings"
  for name in ILP_DB_ADMIN_PASSWORD LIQUIBASE_COMMAND_PASSWORD ILP_APP_PASSWORD; do
    grep -v "^$name=" "$sample" > "$settings"
    run compose "$settings" config
    assert_failure
    assert_output --partial "required variable $name is missing a value"
    echo "$name=" >> "$settings"
    run compose "$settings" config
    assert_failure
    assert_output --partial "required variable $name is missing a value"
  done
}

@test "the data of a developer stays under one name, and the server gets both profiles" {
  assert_equal "$(value .name)" '"ilp"'
  assert_equal "$(value .services.server.environment.SPRING_PROFILES_ACTIVE)" '"local,json-logs"'
}

@test "only this computer reaches the server, at the port of the settings, and nothing outside the set reaches the database" {
  assert_equal "$(ILP_SERVER_PORT=9000 value '[.services.server.ports[] | [.host_ip, .published, .target]]')" '[["127.0.0.1","9000",8080]]'
  # The setting is for the computer: the server itself stays at 8080.
  assert_equal "$(ILP_SERVER_PORT=9000 value '[.services.server.environment | keys[] | select(test("PORT"))]')" '[]'
  assert_equal "$(value '[.services[] | .ports[]? | [.host_ip, .published, .target]]')" '[["127.0.0.1","8080",8080]]'
  assert_equal "$(value '.services.database.ports')" null
}

@test "the data of the database and the files of the server lie in volumes, the files where the image keeps them" {
  local folder
  folder=$(sed -n 's/^ENV ILP_STORAGE_FOLDER=//p' "$root/Dockerfile")
  assert_regex "$folder" '^/home/ilp/.'
  assert_equal "$(value '[.services | to_entries[] | .key as $service | .value.volumes[] | select(.type == "volume") | [$service, .source, .target]] | sort')" \
    "[[\"database\",\"database\",\"/var/lib/postgresql/data\"],[\"server\",\"files\",\"$folder\"]]"
}

@test "each set has volumes of its own, so removing one leaves the data of the others" {
  local name
  for name in ilp ilp-check-121212121212; do
    assert_equal "$(COMPOSE_PROJECT_NAME="$name" value '[.volumes.database.name, .volumes.files.name]')" "[\"${name}_database\",\"${name}_files\"]"
    assert_equal "$(COMPOSE_PROJECT_NAME="$name" value '[.volumes[] | .external, .driver, .driver_opts]')" '[null,null,null,null,null,null]'
  done
}

# Writes the list of README again; when the script fails, the old list stays whole.
# shellcheck disable=SC2016 # bash reads $text when the command runs
WRITE_THE_LIST='text=$(bash .github/tests/readme-docker.sh) && printf "%s\n" "$text" > .github/tests/readme-docker.txt'

@test "README says about Docker what its list says: the section about the set and every other line that names Docker" {
  tr -d '\r' < "$BATS_TEST_DIRNAME/readme-docker.txt" > "$BATS_TEST_TMPDIR/list.txt"
  printf '%s\n' "$(bash "$BATS_TEST_DIRNAME/readme-docker.sh")" > "$BATS_TEST_TMPDIR/readme.txt"
  run diff -u "$BATS_TEST_TMPDIR/list.txt" "$BATS_TEST_TMPDIR/readme.txt"
  if [[ "$status" -ne 0 ]]; then
    fail "README says something else about Docker than its list. After an intended change try the commands, then write the list again, in bash:
$WRITE_THE_LIST
$output"
  fi
}

@test "the list takes whole lines of README and reads nothing inside them" {
  # shellcheck disable=SC2016 # the signs ` of Markdown
  local -a others=('Run Docker.exe  compose down -v.' '| Stop | | `docker compose down`' '   # docker compose down' 'Run [this](docker volume prune).' '<!-- not shown')
  local -a section=('## How to start the application on a computer' '```' 'cd here' '```' '' '### More' '| To do | Command |')
  printf '%s\r\n' '# Title' 'Not this line.' "${others[@]}" "${section[@]}" '## The next section' 'Not this one.' > "$BATS_TEST_TMPDIR/README.md"
  assert_equal "$(bash "$BATS_TEST_DIRNAME/readme-docker.sh" "$BATS_TEST_TMPDIR/README.md")" "$(printf '%s\n' "${others[@]}" "${section[@]}")"
}

@test "the list is written again whole, and when README has no section about the set, the old list stays" {
  mkdir -p "$BATS_TEST_TMPDIR/copy/.github/tests"
  cp "$BATS_TEST_DIRNAME/readme-docker.sh" "$BATS_TEST_TMPDIR/copy/.github/tests/"
  tr -d '\r' < "$root/README.md" > "$BATS_TEST_TMPDIR/copy/README.md"
  cd "$BATS_TEST_TMPDIR/copy"
  bash -c "$WRITE_THE_LIST"
  assert_equal "$(cat .github/tests/readme-docker.txt)" "$(tr -d '\r' < "$BATS_TEST_DIRNAME/readme-docker.txt")"
  echo 'The old list.' > .github/tests/readme-docker.txt
  sed -i 's/^## How to start the application on a computer$/## How to start it/' README.md
  run bash -c "$WRITE_THE_LIST"
  assert_failure
  assert_equal "$(cat .github/tests/readme-docker.txt)" 'The old list.'
}

# Each command of Compose in README names the file, the set and the settings itself.
SET='docker compose --file docker-compose.yml --project-name ilp --env-file .env'

@test "README names Docker only in these commands and words, so no command acts on the set of another project" {
  # Written by hand and never from README: before a command is added here, look which project it chooses.
  local -a commands=("$SET pull" "$SET up -d" "$SET logs server" "$SET down" "$SET exec database psql -U postgres -d ilp"
    'docker volume ls --filter label=com.docker.compose.project=ilp' 'docker build --tag ilp-backend:mine .')
  # shellcheck disable=SC2016 # the signs ` of Markdown
  local -a words=('[`docker-compose.yml`](docker-compose.yml)' '[`Dockerfile`](Dockerfile)' 'Only Docker with Docker Compose is needed, for example Docker Desktop;'
    'Each `docker compose` command names the file' 'otherwise Docker may start' 'started with Docker Compose,' 'so Docker has to be running.')
  # These two commands differ in one word, so each has its whole row, and the one that erases the data stands nowhere else.
  local -a rows=("| Stop the set and keep the data | \`$SET down\` |"
    "| Stop the set and erase the database and the uploaded files: the volumes \`ilp_database\` and \`ilp_files\`, nothing else | \`$SET down --volumes\` |")
  # wrong_in <README>: the rows that it does not have, and every line that still names Docker or --volumes when the rows, the commands and the words are taken out.
  wrong_in() {
    local text part
    text=$(tr -d '\r' < "$1")
    for part in "${rows[@]}"; do
      if [[ "$text" != *$'\n'"$part"$'\n'* ]]; then echo "Not a row of README: $part"; fi
      text=${text//$'\n'"$part"$'\n'/$'\n'}
    done
    # A command stands alone in its signs ` or alone on its line.
    for part in "${commands[@]}"; do
      text=${text//"\`$part\`"/}
      text=${text//$'\n   '"$part"$'\n'/$'\n'}
    done
    for part in "${words[@]}"; do text=${text//"$part"/}; done
    grep -i -e docker -e '--volumes' <<< "$text" || true
  }
  run wrong_in "$root/README.md"
  if [[ -n "$output" ]]; then fail "README names Docker in a new way; a command that acts on this set only, or a word, is added to the lists of this test by hand:"$'\n'"$output"; fi
  # spoil <what stands in README> <what comes in its place>
  spoil() {
    local text spoiled
    text=$(tr -d '\r' < "$root/README.md")
    spoiled=${text/"$1"/"$2"}
    refute [ "$spoiled" = "$text" ]
    refute [ -z "$(wrong_in <(printf '%s\n' "$spoiled"))" ]
  }
  local wrong
  for wrong in 'docker compose up -d' 'docker  compose up -d' $'docker\tcompose up -d' 'docker.exe compose up -d' 'Docker compose up -d' 'docker-compose up -d' \
    "$SET up -d && docker compose down -v" "$SET up -d && docker  compose down -v" "docker  compose down -v # $SET up -d" "$SET --project-name other up -d" \
    "$SET down --volumes" 'docker volume prune'; do
    spoil "   $SET up -d" "   $wrong"
  done
  spoil "\`$SET down\`, otherwise" "\`$SET down\` \`--volumes\`, otherwise"
  for wrong in "${rows[@]}"; do
    spoil "$wrong" "| Note $wrong"
    spoil "$wrong" "$wrong And more."
  done
}

@test "the settings of another project do not choose what the commands of README act on" {
  # They stand in the window and in the file .env.
  mkdir "$BATS_TEST_TMPDIR/here"
  cp "$COMPOSE" "$BATS_TEST_TMPDIR/here/docker-compose.yml"
  cd "$BATS_TEST_TMPDIR/here"
  printf 'services: {other: {image: "other:1", volumes: ["records:/records"]}}\nvolumes: {records: {}}\n' > other.yml
  { cat "$sample"; echo 'COMPOSE_PROJECT_NAME=third'; echo 'COMPOSE_FILE=other.yml'; } > .env
  export COMPOSE_FILE=other.yml COMPOSE_PROJECT_NAME=other COMPOSE_DISABLE_ENV_FILE=true COMPOSE_ENV_FILES=none
  # shellcheck disable=SC2086 # the words of the command
  assert_equal "$($SET config --format json | jq -c '[.name, (.volumes[] | .name)]')" '["ilp","ilp_database","ilp_files"]'
}

@test "nothing else is mounted, and each service has these fields and variables only: another folder would keep the data outside the volume" {
  assert_equal "$(value '[.services | to_entries[] | .key as $service | .value.volumes[] | [$service, .type, (.source // "" | split("/")[-2:] | join("/")), .target, .read_only // false, .volume // {}]] | sort')" \
    '[["database","bind","local/database-accounts.sql","/docker-entrypoint-initdb.d/database-accounts.sql",true,{}],["database","volume","database","/var/lib/postgresql/data",false,{}],["server","volume","files","/home/ilp/files",false,{}]]'
  assert_equal "$(value '.services.database | [to_entries[] | select(.value != null) | .key] | sort')" '["environment","healthcheck","image","networks","volumes"]'
  assert_equal "$(value '.services.server | [to_entries[] | select(.value != null) | .key] | sort')" '["depends_on","environment","image","networks","ports","volumes"]'
  assert_equal "$(value '.services.database.environment | keys')" '["ILP_APP_PASSWORD","LIQUIBASE_COMMAND_PASSWORD","POSTGRES_PASSWORD"]'
  assert_equal "$(value '.services.server.environment | keys')" '["ILP_APP_PASSWORD","ILP_DB_URL","LIQUIBASE_COMMAND_PASSWORD","SPRING_LIQUIBASE_CONTEXTS","SPRING_PROFILES_ACTIVE"]'
}

@test "the port, the image and the examples have a usual value when their setting is left out or empty" {
  local settings="$BATS_TEST_TMPDIR/settings" filter usual
  filter='[.services.server | .ports[0].published, .image, .environment.SPRING_LIQUIBASE_CONTEXTS]'
  usual='["8080","ghcr.io/samitova-ekaterina/ilp-backend:develop","!test"]'
  grep PASSWORD= "$sample" > "$settings"
  assert_equal "$(compose "$settings" config --format json | jq -c "$filter")" "$usual"
  printf 'ILP_SERVER_PORT=\nILP_SERVER_IMAGE=\nILP_LIQUIBASE_CONTEXTS=\n' >> "$settings"
  assert_equal "$(compose "$settings" config --format json | jq -c "$filter")" "$usual"
  grep PASSWORD= "$sample" > "$settings"
  printf 'ILP_SERVER_PORT=9000\nILP_SERVER_IMAGE=a:1\nILP_LIQUIBASE_CONTEXTS=test\n' >> "$settings"
  assert_equal "$(compose "$settings" config --format json | jq -c "$filter")" '["9000","a:1","test"]'
}

@test "the server waits until the account of the application enters the database at its address" {
  # The whole entry: a database that is not required lets the server start without it.
  assert_equal "$(value .services.server.depends_on)" '{"database":{"condition":"service_healthy","required":true}}'
  # The whole check too: a check that is turned off keeps its command.
  assert_equal "$(value '.services.database.healthcheck | to_entries | sort_by(.key) | from_entries')" \
    '{"interval":"2s","retries":30,"start_period":"1m0s","test":["CMD","psql","-h","127.0.0.1","-U","ilp_app","-d","ilp","-c","SELECT 1"],"timeout":"5s"}'
}

@test "the examples are left out unless the settings ask for them" {
  local settings="$BATS_TEST_TMPDIR/settings"
  assert_equal "$(value .services.server.environment.SPRING_LIQUIBASE_CONTEXTS)" '"!test"'
  grep PASSWORD= "$sample" > "$settings"
  assert_equal "$(compose "$settings" config --format json | jq -r .services.server.environment.SPRING_LIQUIBASE_CONTEXTS)" '!test'
  echo 'ILP_LIQUIBASE_CONTEXTS=test' >> "$settings"
  assert_equal "$(compose "$settings" config --format json | jq -r .services.server.environment.SPRING_LIQUIBASE_CONTEXTS)" test
}

@test "each account gets the password of its own setting, the same in the database and in the server" {
  export ILP_DB_ADMIN_PASSWORD=of-admin LIQUIBASE_COMMAND_PASSWORD=of-owner ILP_APP_PASSWORD=of-app
  assert_equal "$(value '[.services.database.environment | .POSTGRES_PASSWORD, .LIQUIBASE_COMMAND_PASSWORD, .ILP_APP_PASSWORD]')" '["of-admin","of-owner","of-app"]'
  assert_equal "$(value '[.services.server.environment | .LIQUIBASE_COMMAND_PASSWORD, .ILP_APP_PASSWORD]')" '["of-owner","of-app"]'
  # The server never gets the password of the administrator.
  assert_equal "$(value '.services.server.environment | [has("POSTGRES_PASSWORD"), has("ILP_DB_ADMIN_PASSWORD")]')" '[false,false]'
}

@test "the file of the accounts reads its passwords from the variables that the database gets, and holds none itself" {
  local accounts="$root/local/database-accounts.sql"
  assert_equal "$(value '[.services.database.volumes[] | select(.type == "bind") | [(.source | split("/")[-2:] | join("/")), .target, .read_only]]')" '[["local/database-accounts.sql","/docker-entrypoint-initdb.d/database-accounts.sql",true]]'
  # Every variable that the file reads is one that the database gets, and every PASSWORD is one of those values.
  assert_equal "$(sed -n 's/^\\getenv [a-z_]* //p' "$accounts" | sort)" $'ILP_APP_PASSWORD\nLIQUIBASE_COMMAND_PASSWORD'
  assert_equal "$(grep -c PASSWORD\  "$accounts")" "$(grep -c -E "PASSWORD :'(owner|app)_password';\$" "$accounts")"
}

@test "the accounts have the rights that README names and no more" {
  # Every line but the empty ones and the comments. The rights come in one piece: a start that is broken off leaves no account without them.
  assert_equal "$(grep -v -E '^[[:space:]]*(--.*)?$' "$root/local/database-accounts.sql")" "$(cat << 'SQL'
\getenv owner_password LIQUIBASE_COMMAND_PASSWORD
\getenv app_password ILP_APP_PASSWORD
CREATE ROLE ilp_owner LOGIN CREATEROLE PASSWORD :'owner_password';
CREATE DATABASE ilp OWNER ilp_owner ENCODING 'UTF8' TEMPLATE template0;
BEGIN;
CREATE ROLE ilp_write NOLOGIN;
CREATE ROLE ilp_app LOGIN PASSWORD :'app_password';
GRANT ilp_write TO ilp_app;
COMMIT;
SQL
  )"
}

@test "the server is the image of develop unless another one is set" {
  assert_equal "$(value .services.server.image)" '"ghcr.io/samitova-ekaterina/ilp-backend:develop"'
  assert_equal "$(ILP_SERVER_IMAGE=ilp-backend:mine value .services.server.image)" '"ilp-backend:mine"'
}

@test "the database is the version of the tests" {
  assert_equal "$(value .services.database.image)" "\"$(grep -o -E 'postgres:[^"]+' "$root/src/test/java/io/github/samitovaekaterina/ilp/TestDatabase.java")\""
}
