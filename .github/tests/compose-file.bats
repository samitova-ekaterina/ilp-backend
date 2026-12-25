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

@test "only this computer reaches the server and the site, at the ports of the settings, and nothing outside the set reaches the database" {
  assert_equal "$(ILP_SERVER_PORT=9000 value '[.services.server.ports[] | [.host_ip, .published, .target]]')" '[["127.0.0.1","9000",8080]]'
  # The setting is for the computer: the server itself stays at 8080.
  assert_equal "$(ILP_SERVER_PORT=9000 value '[.services.server.environment | keys[] | select(test("PORT"))]')" '[]'
  assert_equal "$(ILP_SITE_PORT=9001 value '[.services.site.ports[] | [.host_ip, .published, .target]]')" '[["127.0.0.1","9001",80]]'
  assert_equal "$(value '[.services[] | .ports[]? | [.host_ip, .published, .target]] | sort')" '[["127.0.0.1","8080",8080],["127.0.0.1","8081",80]]'
  assert_equal "$(value '.services.database.ports')" null
}

@test "the data of the database and the files of the server lie in volumes, the files where the image keeps them" {
  local folder
  folder=$(sed -n 's/^ENV ILP_STORAGE_FOLDER=//p' "$root/Dockerfile")
  assert_regex "$folder" '^/home/ilp/.'
  assert_equal "$(value '[.services | to_entries[] | .key as $service | .value.volumes[]? | select(.type == "volume") | [$service, .source, .target]] | sort')" \
    "[[\"database\",\"database\",\"/var/lib/postgresql/data\"],[\"server\",\"files\",\"$folder\"],[\"server\",\"logs\",\"/home/ilp/logs\"]]"
}

# searched <jq filter>: a value of the set with the services of the search in the log.
searched() { compose "$sample" --profile log-search config --format json | jq -c "$1"; }

@test "the services of the search, the volumes and the networks are what their list says, field by field" {
  # Compose 2 names the usual create_host_path: true, and Compose 5 leaves it out.
  compose "$sample" --profile log-search config --format json --no-path-resolution \
    | jq -S '{services: (.services | {elasticsearch, kibana, filebeat}), volumes, networks}
        | del(.services[].volumes[]?.bind.create_host_path | select(. == true))' > "$BATS_TEST_TMPDIR/now.json"
  run diff -u <(tr -d '\r' < "$BATS_TEST_DIRNAME/log-search.json") "$BATS_TEST_TMPDIR/now.json"
  assert_output ''
}

@test "the search in the log starts only when it is asked for, in one version, with a limit of memory" {
  assert_equal "$(value '.services | keys')" '["database","server","site"]'
  assert_equal "$(searched '.services | keys')" '["database","elasticsearch","filebeat","kibana","server","site"]'
  assert_equal "$(searched '[.services | .elasticsearch, .kibana, .filebeat | .image | split(":")[1]] | unique | length')" 1
  assert_equal "$(searched '[.services | .elasticsearch, .kibana, .filebeat | .mem_limit]')" '["1610612736","1610612736","268435456"]'
  # The heap takes half of the memory of Elasticsearch, as its documentation asks.
  assert_equal "$(searched .services.elasticsearch.environment.ES_JAVA_OPTS)" '"-Xms768m -Xmx768m"'
}

@test "without a sign-in only this computer reaches Kibana, and nothing outside the set reaches Elasticsearch" {
  assert_equal "$(ILP_KIBANA_PORT=9002 searched '[.services | .elasticsearch, .kibana, .filebeat | .ports[]? | [.host_ip, .published, .target]]')" '[["127.0.0.1","9002",5601]]'
  grep PASSWORD= "$sample" > "$BATS_TEST_TMPDIR/settings"
  assert_equal "$(compose "$BATS_TEST_TMPDIR/settings" --profile log-search config --format json | jq -c .services.kibana.ports[0].published)" '"5601"'
}

@test "only the log of the server is read, from the file that the server writes, and it is read only" {
  local file folder
  file=$(value .services.server.environment.LOGGING_FILE_NAME | tr -d '"')
  folder=$(searched '.services.filebeat.volumes[] | select(.source == "logs") | [.target, .read_only]')
  assert_equal "$file" /home/ilp/logs/server.log
  assert_equal "$folder" '["/logs",true]'
  # All settings of Filebeat, as Compose reads YAML: one input, and one place where the lines go.
  assert_equal "$({ echo 'x-filebeat:'; sed 's/^/  /' "$root/local/filebeat.yml"; } | docker compose --file "$COMPOSE" --file - --env-file "$sample" config --format json | jq -c '."x-filebeat"')" \
    '{"filebeat.inputs":[{"id":"ilp-server","parsers":[{"ndjson":{"add_error_key":true,"overwrite_keys":true,"target":""}}],"paths":["/logs/'"$(basename "$file")"'"],"type":"filestream"}],"output.elasticsearch":{"hosts":["http://elasticsearch:9200"]}}'
  assert_equal "$(value .services.server.environment.LOGGING_STRUCTURED_FORMAT_FILE)" '"ecs"'
  # The containers of the search see nothing else of the computer: neither Docker nor the files of the application.
  assert_equal "$(searched '[.services | .elasticsearch, .kibana, .filebeat | .volumes[]? | [.type, (.source | split("/")[-2:] | join("/"))]] | sort')" \
    '[["bind","local/filebeat.yml"],["volume","log-position"],["volume","log-search"],["volume","logs"]]'
}

@test "each set has volumes of its own, so removing one leaves the data of the others" {
  local name
  for name in ilp ilp-check-121212121212; do
    assert_equal "$(COMPOSE_PROJECT_NAME="$name" searched '[.volumes[].name] | sort | join(" ")')" "\"${name}_database ${name}_files ${name}_log-position ${name}_log-search ${name}_logs\""
    assert_equal "$(COMPOSE_PROJECT_NAME="$name" searched '[.volumes[] | .external, .driver, .driver_opts] | unique')" '[null]'
  done
}

@test "README says about Docker, word for word, what was checked" {
  cd "$root"
  run bash "$CHECK_README"
  assert_success
}

@test "another word about Docker is refused wherever README has it, and README without the section about the set too" {
  local line
  # shellcheck disable=SC2016 # the signs ` of Markdown
  local -a others=('Run Docker.exe up.' '| Stop | | `compose down` `-v` |' 'Or add `--volumes` to it.' '<!-- not shown' '<details>')
  local -a section=('## How to start the application on a computer' '```' 'cd here' '```' '' '### More' '| To do | Command |')
  printf '%s\n' 'Docker is needed.' "${section[@]}" > "$BATS_TEST_TMPDIR/checked.txt"
  # compare <line>...: the check of a README from Windows that has these lines before the section.
  compare() {
    printf '%s\r\n' '# Title' 'Docker is needed.' "$@" "${section[@]}" '## The next section' 'Not compared.' > "$BATS_TEST_TMPDIR/README.md"
    run bash "$CHECK_README" "$BATS_TEST_TMPDIR/README.md" "$BATS_TEST_TMPDIR/checked.txt"
  }
  compare 'Not compared either.'
  assert_success
  for line in "${others[@]}"; do
    compare "$line"
    assert_failure
    assert_line "+$line"
  done
  section[2]='cd there'
  compare
  assert_failure
  assert_line '-cd here'
  assert_line '+cd there'
  section[0]='## How to start it'
  echo 'Docker is needed.' > "$BATS_TEST_TMPDIR/checked.txt"
  compare
  assert_failure
  assert_output 'README has no section with the title that check-readme.sh names.'
}

@test "the settings of another project do not choose what the commands of README act on" {
  # The commands of Compose in README begin with these words, as the checked text shows.
  local start='docker compose --file docker-compose.yml --project-name ilp --env-file .env' readme="$BATS_TEST_TMPDIR/README.md"
  # starts <README>: how each command that starts the set begins; README may show it more than once.
  starts() { tr -d '\r' < "$1" | sed -n 's/^   \(docker compose .*\) up -d$/\1/p' | sort -u; }
  assert_equal "$(starts "$root/README.md")" "$start"
  printf '   %s up -d\n' "$start" "$start" > "$readme"
  assert_equal "$(starts "$readme")" "$start"
  printf '   %s up -d\n' "$start" "${start/name ilp/name other}" > "$readme"
  refute [ "$(starts "$readme")" = "$start" ]
  echo 'No command here.' > "$readme"
  refute [ "$(starts "$readme")" = "$start" ]
  # The settings of the other project stand in the window and in the file .env.
  mkdir "$BATS_TEST_TMPDIR/here"
  cp "$COMPOSE" "$BATS_TEST_TMPDIR/here/docker-compose.yml"
  cd "$BATS_TEST_TMPDIR/here"
  printf 'services: {other: {image: "other:1", volumes: ["records:/records"]}}\nvolumes: {records: {}}\n' > other.yml
  { cat "$sample"; echo 'COMPOSE_PROJECT_NAME=third'; echo 'COMPOSE_FILE=other.yml'; } > .env
  export COMPOSE_FILE=other.yml COMPOSE_PROJECT_NAME=other COMPOSE_DISABLE_ENV_FILE=true COMPOSE_ENV_FILES=none
  # shellcheck disable=SC2086 # the words of the command
  assert_equal "$($start config --format json | jq -c '[.name, (.volumes[] | .name)]')" '["ilp","ilp_database","ilp_files","ilp_logs"]'
}

@test "nothing else is mounted, and each service has these fields and variables only: another folder would keep the data outside the volume" {
  assert_equal "$(value '[.services | to_entries[] | .key as $service | .value.volumes[]? | [$service, .type, (.source // "" | split("/")[-2:] | join("/")), .target, .read_only // false, .volume // {}]] | sort')" \
    '[["database","bind","local/database-accounts.sql","/docker-entrypoint-initdb.d/database-accounts.sql",true,{}],["database","volume","database","/var/lib/postgresql/data",false,{}],["server","volume","files","/home/ilp/files",false,{}],["server","volume","logs","/home/ilp/logs",false,{}]]'
  assert_equal "$(value '.services.database | [to_entries[] | select(.value != null) | .key] | sort')" '["environment","healthcheck","image","networks","volumes"]'
  assert_equal "$(value '.services.server | [to_entries[] | select(.value != null) | .key] | sort')" '["depends_on","environment","image","networks","ports","volumes"]'
  assert_equal "$(value '.services | keys')" '["database","server","site"]'
  assert_equal "$(value '.services.site | [to_entries[] | select(.value != null) | .key] | sort')" '["build","depends_on","environment","networks","ports"]'
  assert_equal "$(value '.services.database.environment | keys')" '["ILP_APP_PASSWORD","LIQUIBASE_COMMAND_PASSWORD","POSTGRES_PASSWORD"]'
  assert_equal "$(value '.services.server.environment | keys')" '["ILP_APP_PASSWORD","ILP_DB_URL","LIQUIBASE_COMMAND_PASSWORD","LOGGING_FILE_NAME","LOGGING_STRUCTURED_FORMAT_FILE","SPRING_LIQUIBASE_CONTEXTS","SPRING_PROFILES_ACTIVE"]'
}

@test "the port, the image and the examples have a usual value when their setting is left out or empty" {
  local settings="$BATS_TEST_TMPDIR/settings" filter usual
  filter='[(.services.server | .ports[0].published, .image, .environment.SPRING_LIQUIBASE_CONTEXTS), (.services.site | .ports[0].published, .build.context)]'
  usual="[\"8080\",\"ghcr.io/samitova-ekaterina/ilp-backend:develop\",\"!test\",\"8081\",\"$(cd "$(dirname "$COMPOSE")/.." && pwd)/ilp-frontend\"]"
  # The sample names the same values.
  assert_equal "$(value "$filter")" "$usual"
  grep PASSWORD= "$sample" > "$settings"
  assert_equal "$(compose "$settings" config --format json | jq -c "$filter")" "$usual"
  printf 'ILP_SERVER_PORT=\nILP_SERVER_IMAGE=\nILP_LIQUIBASE_CONTEXTS=\nILP_SITE_PORT=\nILP_FRONTEND_FOLDER=\n' >> "$settings"
  assert_equal "$(compose "$settings" config --format json | jq -c "$filter")" "$usual"
  grep PASSWORD= "$sample" > "$settings"
  printf 'ILP_SERVER_PORT=9000\nILP_SERVER_IMAGE=a:1\nILP_LIQUIBASE_CONTEXTS=test\nILP_SITE_PORT=9001\nILP_FRONTEND_FOLDER=/a folder\n' >> "$settings"
  assert_equal "$(compose "$settings" config --format json | jq -c "$filter")" '["9000","a:1","test","9001","/a folder"]'
}

@test "the site is built from the folder of the front end and sends the requests to the server of the set" {
  local name address
  # No name of an image: the command pull would look for it in a registry and fail.
  assert_equal "$(ILP_FRONTEND_FOLDER=/front value '.services.site | [.build, .image, .environment]')" \
    '[{"context":"/front","dockerfile":"Dockerfile"},null,{"ILP_SERVER_ADDRESS":"http://server:8080"}]'
  # README puts the front end into the folder of the sample and opens Kibana and the site at the ports of the sample.
  assert_equal "$(grep -c -x " *git clone https://github.com/samitova-ekaterina/ilp-frontend.git $(sed -n 's/^ILP_FRONTEND_FOLDER=//p' "$sample")" "$root/README.md")" 1
  for name in ILP_SITE_PORT ILP_KIBANA_PORT; do
    address="http://localhost:$(sed -n "s/^$name=//p" "$sample")"
    grep -q -F -e "[\`$address\`]($address)" "$root/README.md" || fail "README does not open $address."
  done
  # The site starts after the server and does not wait for it to be healthy.
  assert_equal "$(value .services.site.depends_on)" '{"server":{"condition":"service_started","required":true}}'
}

@test "the sample names every setting of the Compose file but the image of the server" {
  assert_equal "$(compose "$sample" --profile log-search config --variables --format json | jq -r 'keys[] | select(. != "ILP_SERVER_IMAGE")' | sort)" \
    "$(sed -n 's/^\([A-Z_]*\)=.*/\1/p' "$sample" | sort)"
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
