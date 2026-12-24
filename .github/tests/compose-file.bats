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

# docker_in <file>: every place of README that names Docker in code, whole and in its order, one on a line: a block of code or a piece of a line
# between two signs `. Nothing is searched for inside of it, so a comment, another command or another way of writing makes it another text.
# A place that is written in a way that README does not use is printed after the word UNKNOWN. In a text Docker is the name of the product.
docker_in() {
  tr -d '\r' < "$1" | awk '
    function unknown() { print "UNKNOWN " NR ": " $0 }
    function names_docker(text) { return tolower(text) ~ /docker/ }
    # The only fences in use: three signs, a word for the language, and three signs at the end.
    block && /^ *``` *$/ { if (names_docker(code)) print code; block = 0; next }
    block { line = $0; sub(/^ +/, "", line); code = code (code == "" ? "" : "\\n") line; next }
    /^ *```[^`]*$/ { block = 1; code = ""; next }
    /<!--|^[ \t>]*(```|~~~|<)/ { unknown(); next }
    /^\|[-:| ]+\|$/ { width = gsub(/\|/, "") }
    !names_docker($0) { next }
    /^(    |[ ]*\t|[ ]*>|[ ]*\[[^]]*\]:)|``/ { unknown(); next }
    {
      line = $0
      gsub(/\]\([^)`]*\)/, "]", line)
      count = split(line, piece, "`")
      if (count % 2 == 0) { unknown(); next }
      cells = 0
      for (i = 1; i <= count; i += 2) {
        # A row of a table shows as many cells as its head has: what stands after one more sign | is not shown.
        cells += gsub(/\|/, "", piece[i])
        if (piece[i] ~ /Docker[- ]compose/) { unknown(); next }
        gsub(/Docker/, "", piece[i])
        if (names_docker(piece[i])) { unknown(); next }
      }
      if (/^\|/ && cells != width) { unknown(); next }
      for (i = 2; i <= count; i += 2) if (names_docker(piece[i]) && piece[i] !~ /^(docker-compose\.yml|Dockerfile)$/) print piece[i]
    }
    END { if (block) unknown() }'
}

@test "the commands of README name the set themselves, so the settings of another project do not choose what is erased" {
  local begin='docker compose --file docker-compose.yml --project-name ilp --env-file .env '
  # Every command of Docker in README, in its order.
  assert_equal "$(docker_in "$root/README.md")" "$(printf '%s\n' 'docker compose' "${begin}pull" "${begin}up -d" "${begin}up -d" "${begin}logs server" "${begin}down" \
    'docker volume ls --filter label=com.docker.compose.project=ilp' "${begin}down --volumes" 'docker build --tag ilp-backend:mine .' "${begin}up -d" \
    "${begin}down" "${begin}exec database psql -U postgres -d ilp")"
  # What README says about the two commands that differ in one word.
  grep -q -F -x "| Stop the set and keep the data | \`${begin}down\` |" "$root/README.md"
  grep -q -F -x "| Stop the set and erase the database and the uploaded files: the volumes \`ilp_database\` and \`ilp_files\`, nothing else | \`${begin}down --volumes\` |" "$root/README.md"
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

@test "a command of Docker that README adds, changes or hides is seen" {
  local text begin='docker compose --file docker-compose.yml --project-name ilp --env-file .env' spoiled="$BATS_TEST_TMPDIR/README.md" command from to more count=0
  text=$(cat "$root/README.md")
  # spoil <README>: it has to be another text, and the list of its commands another list.
  spoil() {
    refute [ "$1" = "$text" ]
    printf '%s\n' "$1" > "$spoiled"
    refute [ "$(docker_in "$spoiled")" = "$(docker_in "$root/README.md")" ]
  }
  # Each command: without it, in a comment, after another command, as a text to print, twice, and with something after it.
  while IFS= read -r command; do
    count=$((count + 1))
    # shellcheck disable=SC2016 # the signs ` of Markdown
    for from in '`'"$command"'`' $'\n   '"$command"$'\n'; do
      if [[ "$text" != *"$from"* ]]; then continue; fi
      for to in '' "# $command" "docker compose down -v # $command" "docker compose ps # $command" "echo $command" "$command; $command" "$command && docker volume prune" \
        "$command # all" "$command -v" "$command \\" "${command/docker/docker.exe}" "${command/docker/Docker}" "${command/docker/\/usr\/bin\/docker}" "${command/ /  }" " $command"; do
        # Spaces before a command in a block of code mean nothing.
        if [[ "$to" = " $command" && "$from" = $'\n'* ]]; then continue; fi
        spoil "${text/"$from"/"${from/"$command"/"$to"}"}"
      done
    done
  done < <(docker_in "$root/README.md" | sort -u)
  assert_equal "$count" 9
  # The name of the set and its file are lost, so the settings of the window choose what is erased.
  spoil "${text/"$begin down --volumes"/docker compose --env-file .env down --volumes}"
  # A command that is hidden from the reader, also by one more sign | in the row of its table.
  spoil "${text/"Stop the set and keep the data"/"Stop the set | and keep the data"}"
  spoil "${text/"3. Start the set"/Then <!--$'\n'3. Start the set}"
  # In another part of README, in all the ways of Markdown and of the three command lines.
  while IFS= read -r more; do
    spoil "$text"$'\n\n'"$(printf '%b' "$more")"
  done << 'EOT'
Clean up with `docker compose down -v`.
Clean up with docker compose down -v.
Clean up with `docker compose\ndown -v`.
Clean up with `sudo\ndocker compose down -v`.
Clean up with ``docker compose down -v``.
Clean up with ``Docker volume prune``.
Clean up with Docker compose down -v.
- docker compose down -v
    docker compose down -v
    Docker compose down -v
    Docker volume prune
\tDocker volume prune
    /usr/bin/docker compose down -v
    docker compose `\n      down --volumes
```docker compose down -v```
```\ndocker compose down -v\n```
```\n# docker compose down -v\n```
```bash\ndocker volume rm `docker volume ls -q`\n```
```bash\ndocker volume rm $(docker volume ls -q)\n```
```bash\ndocker \\\n  compose \\\n  down -v\n```
```powershell\ndocker compose `\n  down --volumes\n```
```\r\ndocker ^\r\n  volume prune\r\n```
```\ncd here\nDocker compose down\n```
```\ndocker compose down -v
~~~\ndocker compose down -v\n~~~
~~~\nDocker volume prune\n~~~
> ```\n> docker compose down -v\n> ```
> Docker volume prune
Run `cd here && DOCKER_HOST=a docker volume prune`.
Run `docker ps -q | xargs docker rm`.
Run `docker-compose.exe down -v`.
Run `docker.cmd volume prune`.
Run `DOCKER volume prune`.
Run `& "C:/Program Files/Docker/docker.exe" compose down -v`.
<code>docker compose down -v</code>
See [this](`docker compose down -v`).
Run `docker compose` with `down -v`.
[//]: # (Run `docker compose down -v`.)
| a | b | `docker compose down -v` |
Run `docker build --file Dockerfile`.
<details>\n\n`docker compose down -v`
EOT
  # The ends of the lines may be those of Windows.
  sed 's/$/\r/' "$root/README.md" > "$spoiled"
  assert_equal "$(docker_in "$spoiled")" "$(docker_in "$root/README.md")"
  # The name of the product and of a file is not a command.
  while IFS= read -r more; do
    printf '%s\n\n%s\n' "$text" "$more" > "$spoiled"
    assert_equal "$(docker_in "$spoiled")" "$(docker_in "$root/README.md")"
  done << 'EOT'
Docker Compose is needed, and Docker Desktop has it.
See [`docker-compose.yml`](docker-compose.yml) and [the images](https://hub.docker.com/_/postgres).
It uses a `Dockerfile`.
EOT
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
