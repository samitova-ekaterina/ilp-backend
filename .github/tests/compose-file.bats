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

# about_docker <README>: the whole section about the set on a computer and, from the rest, every line that names Docker or hides a part of the text.
about_docker() {
  tr -d '\r' < "$1" | awk '
    /^## / { section = ($0 == "## How to start the application on a computer") }
    section { found = 1 }
    section || tolower($0) ~ /docker|<!--|<details/
    # Under another title the section would be left out without a word.
    END { if (!found) { print "README has no section with the title that compose-file.bats names." > "/dev/stderr"; exit 1 } }
  '
}

@test "README says about Docker, word for word, what was checked: no other command or word gets in unseen" {
  # The checked text is changed by hand only. No command writes it anew: such a command would accept anything that README says.
  about_docker "$root/README.md" > "$BATS_TEST_TMPDIR/readme.txt"
  tr -d '\r' < "$BATS_TEST_DIRNAME/readme-docker.txt" > "$BATS_TEST_TMPDIR/checked.txt"
  run diff -u --label checked "$BATS_TEST_TMPDIR/checked.txt" --label README "$BATS_TEST_TMPDIR/readme.txt"
  if [[ "$status" -ne 0 ]]; then
    fail "README says something else about Docker than the text that was checked. Look what each changed command does and which project it chooses.
Only then change the same lines of .github/tests/readme-docker.txt by hand: the lines with + are those of README.
$output"
  fi
}

@test "of README whole lines are taken, nothing inside them is judged, and without the section about the set the check fails" {
  # shellcheck disable=SC2016 # the signs ` of Markdown
  local -a others=('Run Docker.exe  compose down -v.' '| Stop | | `docker compose down` `-v` |' '   # docker compose down' 'Run [this](docker volume prune).' '<!-- not shown')
  local -a section=('## How to start the application on a computer' '```' 'cd here' '```' '' '### More' '| To do | Command |')
  printf '%s\r\n' '# Title' 'Not this line.' "${others[@]}" "${section[@]}" '## The next section' 'Not this one.' > "$BATS_TEST_TMPDIR/README.md"
  assert_equal "$(about_docker "$BATS_TEST_TMPDIR/README.md")" "$(printf '%s\n' "${others[@]}" "${section[@]}")"
  sed -i 's/^## How to start the application on a computer/## How to start it/' "$BATS_TEST_TMPDIR/README.md"
  run about_docker "$BATS_TEST_TMPDIR/README.md"
  assert_failure
}

@test "the settings of another project do not choose what the commands of README act on" {
  # The command that starts the set, as README gives it. The other commands begin with the same words, as the checked text shows.
  local start
  start=$(tr -d '\r' < "$root/README.md" | sed -n 's/^   \(docker compose .*\) up -d$/\1/p')
  assert_equal "$start" 'docker compose --file docker-compose.yml --project-name ilp --env-file .env'
  # The settings of the other project stand in the window and in the file .env.
  mkdir "$BATS_TEST_TMPDIR/here"
  cp "$COMPOSE" "$BATS_TEST_TMPDIR/here/docker-compose.yml"
  cd "$BATS_TEST_TMPDIR/here"
  printf 'services: {other: {image: "other:1", volumes: ["records:/records"]}}\nvolumes: {records: {}}\n' > other.yml
  { cat "$sample"; echo 'COMPOSE_PROJECT_NAME=third'; echo 'COMPOSE_FILE=other.yml'; } > .env
  export COMPOSE_FILE=other.yml COMPOSE_PROJECT_NAME=other COMPOSE_DISABLE_ENV_FILE=true COMPOSE_ENV_FILES=none
  # shellcheck disable=SC2086 # the words of the command
  assert_equal "$($start config --format json | jq -c '[.name, (.volumes[] | .name)]')" '["ilp","ilp_database","ilp_files"]'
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
