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

# code_and_text_of <file>: a file in Markdown, one command or one piece of a text on a line, after the letter C for code and T for text. In a block of
# code a command goes on after \ (Bash), ` (PowerShell) or ^ (cmd) at the end of its line; in a text a line ends only where its paragraph does.
code_and_text_of() {
  tr -d '\r' < "$1" | awk '
    function tell(kind, text) { gsub(/[;&|]|\$\(/, "\n" kind " ", text); print kind " " text }
    function tell_paragraph(   piece, count, i) {
      count = split(paragraph, piece, "`")
      for (i = 1; i <= count; i++) { gsub(/\n/, i % 2 ? "\nT " : " ", piece[i]); tell(i % 2 ? "T" : "C", piece[i]) }
      paragraph = ""
    }
    # A block of code can stand in a quotation or in a list. It ends with the signs that it began with, and one line of code has them on both sides.
    { line = $0; sub(/^[ \t>]*(([-*+]|[0-9]+[.)])[ \t]+)?/, "", line); mark = match(line, /^(```+[^`]*|~~~+.*)$/) ? line : "" }
    !block && mark { tell_paragraph(); match(mark, /^(`+|~+)/); block = substr(mark, 1, RLENGTH); next }
    block && index(mark, block) == 1 && mark ~ /^(`+|~+)[ \t]*$/ { tell("C", command); command = block = ""; next }
    block { goes_on = sub(/([\\^]|[ \t]`)[ \t]*$/, " "); command = command $0; if (!goes_on) { tell("C", command); command = "" }; next }
    /^[ \t]*$/ { tell_paragraph(); next }
    { paragraph = paragraph "\n" $0 }
    END { tell_paragraph(); tell("C", command) }'
}

# commands_of <file>: the commands of Docker in the whole file, each on a line of its own. In code the program may also be named with its folder, with
# an ending, in quotes and with capital letters, as Windows allows; in a text only docker in small letters is a command: Docker is the name of the product.
commands_of() {
  local docker="docker\\(-compose\\)\\{0,1\\}\\(\\.exe\\|\\.cmd\\)\\{0,1\\}[\"']\\{0,1\\}[[:space:]].*[^[:space:]]"
  code_and_text_of "$1" \
    | sed -n -e "s/^T \\(.*[^A-Za-z0-9_.\\/-]\\)\\{0,1\\}\\($docker\\)[[:space:]]*\$/\\2/p" -e "s/^C \\(.*[^A-Za-z0-9_.-]\\)\\{0,1\\}\\($docker\\)[[:space:]]*\$/\\2/Ip" \
    | grep -v -x 'docker compose'
}

@test "the commands of README name the set themselves, so the settings of another project do not choose what is erased" {
  local begin='docker compose --file docker-compose.yml --project-name ilp --env-file .env '
  # Every command of Docker in README, in its order, each one alone: also one in the middle of a line or written in another way.
  assert_equal "$(commands_of "$root/README.md")" "$(printf '%s\n' "${begin}pull" "${begin}up -d" "${begin}up -d" "${begin}logs server" "${begin}down" \
    'docker volume ls --filter label=com.docker.compose.project=ilp' "${begin}down --volumes" 'docker build --tag ilp-backend:mine .' "${begin}up -d" \
    "${begin}down" "${begin}exec database psql -U postgres -d ilp")"
  # The same beginning with the settings of another project, in the window and in the file .env.
  mkdir "$BATS_TEST_TMPDIR/here"
  cp "$COMPOSE" "$BATS_TEST_TMPDIR/here/docker-compose.yml"
  cd "$BATS_TEST_TMPDIR/here"
  printf 'services: {other: {image: "other:1", volumes: ["records:/records"]}}\nvolumes: {records: {}}\n' > other.yml
  { cat "$sample"; echo 'COMPOSE_PROJECT_NAME=third'; echo 'COMPOSE_FILE=other.yml'; } > .env
  export COMPOSE_FILE=other.yml COMPOSE_PROJECT_NAME=other COMPOSE_DISABLE_ENV_FILE=true COMPOSE_ENV_FILES=none
  # shellcheck disable=SC2086 # the words of the command
  assert_equal "$($begin config --format json | jq -c '[.name, (.volumes[] | .name)]')" '["ilp","ilp_database","ilp_files"]'
}

@test "a command of Docker that README adds in any way is seen" {
  local more spoiled="$BATS_TEST_TMPDIR/README.md" down='--env-file .env down`' text
  text=$(cat "$root/README.md")
  for more in '--env-file .env down; docker compose down --volumes`' '--env-file .env down && docker compose down --volumes`' '--env-file .env down`, then `docker  compose down --volumes`' \
    '--env-file .env down`, then `docker-compose down --volumes`' '--env-file .env down`, then `sudo docker volume prune`' '--env-file .env  down`' '--env-file .env down -v`'; do
    echo "${text/"$down"/"$more"}" > "$spoiled"
    refute [ "$(commands_of "$spoiled")" = "$(commands_of "$root/README.md")" ]
  done
  # Also in another part of README, each with the lines that have to be seen (! stands for |): in a text, in a block of code, on two lines and with other names.
  local down='docker compose down -v' prune='docker volume prune' seen
  while IFS='|' read -r more seen; do
    printf '%s\n\n%b\n' "$text" "${more//!/|}" > "$spoiled"
    assert_equal "$(commands_of "$spoiled" | tr -s ' ')" "$(commands_of "$root/README.md"; printf '%b' "${seen//,/\\n}")"
  done << EOT
Clean up with \`$down\`.|$down
Clean up with $down|$down
Clean up with \`docker compose\\ndown -v\`.|$down
$down\\n$prune|$down,$prune
- $down\\n- $prune|$down,$prune
    $down\\n    $prune|$down,$prune
\`\`\`$down\`\`\`|$down
\`\`\`\\n$down\\n$prune\\n\`\`\`|$down,$prune
Text\\n  \`\`\`\\n  Docker compose down\\n  \`\`\`\\nText \`Docker volume prune\`|Docker compose down,Docker volume prune
- \`\`\`\\n  $down\\n  $prune\\n  \`\`\`|$down,$prune
> \`\`\`\\n> $down\\n> $prune\\n> \`\`\`|$down,$prune
\`\`\`powershell\\ndocker compose \`\\n  down -v\\n\`\`\`|$down
\`\`\`\\ndocker \\\\\\n  compose \\\\\\n  down -v\\n\`\`\`|$down
~~~\\r\\ndocker ^\\r\\n  volume prune\\r\\n~~~|$prune
\`\`\`\\ndocker volume rm \`docker volume ls -q\`\\n$down\\n\`\`\`|docker volume ls -q\`,$down
~~~\\n\`\`\`\\n$down\\n$prune\\n~~~|$down,$prune
Run \`docker ps -a; $down && $prune\`.|docker ps -a,$down,$prune
\`docker rm \$(docker ps -q)\`|docker rm,docker ps -q)
\`docker ps -q ! xargs docker rm\`|docker ps -q,docker rm
Run \`docker-compose.exe down -v\`.|docker-compose.exe down -v
Run \`docker.cmd volume prune\`.|docker.cmd volume prune
Run \`/usr/bin/docker compose down -v\`.|$down
Run \`& "C:/Program Files/Docker/docker.exe" compose down -v\`.|docker.exe" compose down -v
\`\`\`\\n$down \\\\|$down
EOT
  # The name of the product, of a file and of a folder is not a command.
  for more in 'Docker Compose is needed.' 'See `docker-compose.yml`, `local/docker` and docs/docker compose.' 'Start `Docker` first.' 'It uses `docker compose`.'; do
    printf '%s\n\n%s\n' "$text" "$more" > "$spoiled"
    assert_equal "$(commands_of "$spoiled")" "$(commands_of "$root/README.md")"
  done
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
