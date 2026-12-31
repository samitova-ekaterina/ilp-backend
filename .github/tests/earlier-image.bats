#!/usr/bin/env bats
# The return to an earlier version: the script that finds its image, on a real git repository and with a fake registry, and the workflow of the return.

setup() {
  load helpers
  prepare_step
  use_fake_docker
  export GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_NOSYSTEM=1
  export GIT_AUTHOR_NAME=test GIT_AUTHOR_EMAIL=test@example.com GIT_COMMITTER_NAME=test GIT_COMMITTER_EMAIL=test@example.com
  git init --quiet --initial-branch=develop "$BATS_TEST_TMPDIR/repo"
  cd "$BATS_TEST_TMPDIR/repo" || return 1
  # The place where the form was sent and the place on GitHub are one here, so develop has not moved in between.
  git remote add origin .
  # develop: a commit before the first version; the first version with two migrations and a tag; a merged branch; a version of the code alone; the head.
  change src/Main.java
  BEFORE=$(git rev-parse HEAD)
  change "$LIST" "$MIGRATIONS/0001_users.sql" "$MIGRATIONS/0002_groups.sql" src/Main.java
  FIRST=$(git rev-parse HEAD)
  # A version tag of GitHub can be a plain one or one with a text; this one has a text.
  git tag --annotate --message "The first version" v0.1.0
  git switch --quiet --create branch
  change "$LIST" "$MIGRATIONS/0003_materials.sql" src/Materials.java
  MERGED=$(git rev-parse HEAD)
  git switch --quiet develop
  git merge --quiet --no-ff --message merge branch
  SECOND=$(git rev-parse HEAD)
  change src/Main.java src/main/resources/db/changelog/notes.md
  GITHUB_SHA=$(git rev-parse HEAD)
  export GITHUB_SHA
  unset VERSION KEEP_MIGRATIONS
}

teardown() {
  check_fake_commands
}

LIST=src/main/resources/db/changelog/db.changelog-master.yaml
MIGRATIONS=src/main/resources/db/changelog/migrations

# change <file>...: adds a line to each file, creating it and its folder when needed, and commits.
change() {
  local file
  for file in "$@"; do
    mkdir -p "$(dirname "$file")"
    echo "a line" >> "$file"
  done
  git add --all
  git commit --quiet --message change
}

# return_to <version> [<the second field of the form>]: an empty field stays empty.
return_to() {
  : > "$GITHUB_OUTPUT"
  run env VERSION="$1" KEEP_MIGRATIONS="${2-false}" bash "$EARLIER_IMAGE"
}

@test "an earlier commit that knows every migration gets its image, by its checksum" {
  answer 1 0 "$(description "$DIGEST_A" "$IMAGE:$SECOND")" "$IMAGE:$SECOND"
  return_to "$SECOND"
  assert_success
  assert_output "The image to deploy: $IMAGE@$DIGEST_A, of the commit $SECOND."
  assert_equal "$(step_output)" $'migrations=0\ncommit='"$SECOND"$'\naddress='"$IMAGE@$DIGEST_A"
}

@test "the newest commit can be named too: that is the way forward after a return" {
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  return_to "$GITHUB_SHA"
  assert_success
  assert_equal "$(step_output)" $'migrations=0\ncommit='"$GITHUB_SHA"$'\naddress='"$IMAGE@$DIGEST_A"
}

@test "the files of the migrations that the version may not know are named, and without the agreement of the owner nothing is deployed" {
  local field
  for field in false '' yes TRUE none; do
    if [[ "$field" = none ]]; then
      : > "$GITHUB_OUTPUT"
      run env -u KEEP_MIGRATIONS VERSION=v0.1.0 bash "$EARLIER_IMAGE"
    else
      return_to v0.1.0 "$field"
    fi
    assert_failure
    assert_output "The database keeps what other versions have applied. Files of the migrations changed after $FIRST or taken away before it, 2 in all:
$LIST
$MIGRATIONS/0003_materials.sql
The version may not work with them; nothing is deployed. To deploy it all the same, start the action again and tick the second field."
    assert_equal "$(step_output)" "migrations=2"
  done
  assert_equal "$(calls_of 'imagetools')" 0
}

@test "a text next to the migrations is not one of them, and a file that joins their list later is noticed" {
  change src/main/resources/db/changelog/notes.md "$MIGRATIONS/README.md"
  GITHUB_SHA=$(git rev-parse HEAD)
  answer 1 0 "$(description "$DIGEST_A" "$IMAGE:$SECOND")" "$IMAGE:$SECOND"
  return_to "$SECOND"
  assert_success
  assert_line "The image to deploy: $IMAGE@$DIGEST_A, of the commit $SECOND."
  change "$LIST"
  GITHUB_SHA=$(git rev-parse HEAD)
  return_to "$SECOND"
  assert_failure
  assert_line "$LIST"
  assert_equal "$(step_output)" "migrations=1"
}

@test "the script looks where the application keeps the list of its migrations" {
  local folder
  folder="$BATS_TEST_DIRNAME/../../$(sed -n 's/^changelog=//p' "$EARLIER_IMAGE")"
  assert [ -f "$folder/$(basename "$LIST")" ]
  assert [ -f "$folder/migrations/0001_schemas_and_country.sql" ]
}

@test "with the agreement of the owner the version is found by its tag, and the migrations are named all the same" {
  change "$MIGRATIONS/0004_lessons.sql"
  GITHUB_SHA=$(git rev-parse HEAD)
  answer 1 0 "$(description "$DIGEST_B" "$IMAGE:$FIRST")" "$IMAGE:$FIRST"
  return_to v0.1.0 true
  assert_success
  assert_line "The database keeps what other versions have applied. Files of the migrations changed after $FIRST or taken away before it, 3 in all:"
  assert_line "$MIGRATIONS/0003_materials.sql"
  assert_line "$MIGRATIONS/0004_lessons.sql"
  assert_equal "$(step_output)" $'migrations=3\ncommit='"$FIRST"$'\naddress='"$IMAGE@$DIGEST_B"
}

@test "a migration that was changed, renamed or taken away later is named too" {
  git mv "$MIGRATIONS/0001_users.sql" "$MIGRATIONS/0001_people.sql"
  echo "another line" >> "$MIGRATIONS/0002_groups.sql"
  git rm --quiet "$MIGRATIONS/0003_materials.sql"
  git add --all
  git commit --quiet --message change
  GITHUB_SHA=$(git rev-parse HEAD)
  return_to "$SECOND"
  assert_failure
  assert_equal "$(step_output)" "migrations=4"
}

@test "a migration that came and was taken away again is named once, after the version or before it: the database has applied it" {
  local version
  change "$MIGRATIONS/0004_lessons.sql"
  git revert --no-edit HEAD > /dev/null
  version=$(git rev-parse HEAD)
  change src/Main.java
  GITHUB_SHA=$(git rev-parse HEAD)
  for version in "$SECOND" "$version"; do
    return_to "$version"
    assert_failure
    assert_line "$MIGRATIONS/0004_lessons.sql"
    assert_equal "$(step_output)" "migrations=1"
  done
}

@test "a command that fails without a word before the files of the migrations are counted ends the return, also with the agreement" {
  local version agreement command number arguments
  change "$MIGRATIONS/0004_lessons.sql"
  git revert --no-edit HEAD > /dev/null
  version=$(git rev-parse HEAD)
  change src/Main.java
  GITHUB_SHA=$(git rev-parse HEAD)
  # The file came and went after the first of these versions and before the second one, so each of the two lists is the one that holds it.
  for version in "$SECOND" "$version"; do
    for agreement in false true; do
      while read -r command number arguments; do
        : > "$GITHUB_OUTPUT"
        VERSION="$version" KEEP_MIGRATIONS="$agreement" run_failing "$command" "$number" "$arguments" "$EARLIER_IMAGE"
        assert_named earlier-image.sh
        assert_equal "$command $number: $(step_output)" "$command $number: "
      done << 'CALLS'
git 1 "rev-parse FETCH_HEAD"
git 1 log*
git 2 log*
git 1 ls-tree*
sort 1 *
sort 2 *
sort 3 *
comm 1 *
sed 1 *
wc 1 *
CALLS
    done
  done
  assert_equal "$(calls_of 'imagetools')" 0
}

@test "a migration that was taken away and came back before the version is known to it" {
  change "$MIGRATIONS/0004_lessons.sql"
  git revert --no-edit HEAD > /dev/null
  git revert --no-edit HEAD > /dev/null
  GITHUB_SHA=$(git rev-parse HEAD)
  answer 1 0 "$(description "$DIGEST_A")" "$IMAGE:$GITHUB_SHA"
  return_to "$GITHUB_SHA"
  assert_success
  assert_equal "$(step_output)" $'migrations=0\ncommit='"$GITHUB_SHA"$'\naddress='"$IMAGE@$DIGEST_A"
}

@test "a run whose form was sent before the newest commit of develop is refused: it does not know what came since" {
  # The copy of the run does not know it either; only GitHub does.
  git clone --quiet . "$BATS_TEST_TMPDIR/github"
  git remote set-url origin "$BATS_TEST_TMPDIR/github"
  (cd "$BATS_TEST_TMPDIR/github" && change "$LIST" "$MIGRATIONS/0004_lessons.sql")
  for agreement in false true; do
    return_to "$SECOND" "$agreement"
    assert_failure
    assert_output "develop has moved on since the form was sent; nothing is deployed. Start the action anew and fill in its form."
    assert_equal "$(step_output)" ""
  done
  git remote set-url origin "$BATS_TEST_TMPDIR/nothing"
  return_to "$SECOND" true
  assert_failure
  assert_line "GitHub did not say where develop stands now; nothing is deployed."
  assert_equal "$(step_output)" ""
  assert_equal "$(calls_of 'imagetools')" 0
}

@test "the first version is the oldest one that can be brought back, by its tag and by its commit" {
  local version call=0
  git tag v0.0.9 "$BEFORE"
  for version in "$BEFORE" v0.0.9; do
    return_to "$version" true
    assert_failure
    assert_output "$BEFORE is older than v0.1.0, the first version that a return can bring back; nothing is deployed."
    assert_equal "$(step_output)" ""
  done
  assert_equal "$(calls_of 'imagetools')" 0
  for version in "$FIRST" v0.1.0; do
    call=$((call + 1))
    answer "$call" 0 "$(description "$DIGEST_B" "$IMAGE:$FIRST")" "$IMAGE:$FIRST"
    return_to "$version" true
    assert_success
  done
  # Without its tag no version is known to be new enough.
  git tag --delete v0.1.0 > /dev/null
  return_to "$SECOND" true
  assert_failure
  assert_line "$SECOND is older than v0.1.0, the first version that a return can bring back; nothing is deployed."
}

@test "only a whole commit or a version tag is taken, and neither reaches git as an option" {
  local version
  for version in '' develop HEAD "${SECOND:0:7}" "${SECOND^^}" "$SECOND " " $SECOND" "$SECOND"$'\n'"$FIRST" 0.1.0 v0.1 v0.1.0-rc1 v0.1.0.1 'v0.1.0^{commit}' --all "$IMAGE@$DIGEST_A" "$DIGEST_A"; do
    return_to "$version" true
    assert_failure
    assert_output "The version must be a commit of develop, all 40 characters, or a version tag like v0.1.0; nothing is deployed."
    assert_equal "$(step_output)" ""
  done
  assert_equal "$(calls_of 'imagetools')" 0
}

@test "a tag that is not there, a commit of a merged branch and an unknown commit are refused with the reason" {
  return_to v9.9.9 true
  assert_failure
  assert_output "There is no version v9.9.9; nothing is deployed."
  # A branch with the name of a version is not a version.
  git branch v9.9.9
  return_to v9.9.9 true
  assert_failure
  assert_output "There is no version v9.9.9; nothing is deployed."
  for commit in "$MERGED" 1111111111111111111111111111111111111111; do
    return_to "$commit" true
    assert_failure
    assert_output "$commit is not a commit of develop itself; nothing is deployed."
    assert_equal "$(step_output)" ""
  done
  assert_equal "$(calls_of 'imagetools')" 0
}

@test "a commit without an image and an unclear answer of the registry are told apart, and neither deploys anything" {
  answer 1 1 "$(missing "$IMAGE:$SECOND")" "$IMAGE:$SECOND"
  return_to "$SECOND"
  assert_failure
  assert_output --partial "There is no image of $SECOND: only a commit whose checks are all green"
  assert_equal "$(step_output)" "migrations=0"
  answer 2 1 "$(status_error '401 Unauthorized')" "$IMAGE:$SECOND"
  answer 3 0 "$(no_checksum "$IMAGE:$SECOND")" "$IMAGE:$SECOND"
  for _ in 1 2; do
    return_to "$SECOND"
    assert_failure
    assert_output --partial "The registry gave no clear answer about the image of $SECOND; nothing is deployed."
    assert_equal "$(step_output)" "migrations=0"
  done
}

@test "the return gets the whole history with the tags, and the scripts of its own run" {
  # The outline is written again after an intended change, so this setting is checked by itself too.
  assert_equal "$(sed -n '/^        uses: actions\/checkout/,/^      - /p' "$RETURN_WORKFLOW" | sed '$d; /^ *#/d; s/checkout@.*/checkout/')" "        uses: actions/checkout
        with:
          fetch-depth: 0"
}

@test "the workflow of the return has the triggers, the rights, the values, the commands and the order of its outline" {
  bash "$BATS_TEST_DIRNAME/workflow-outline.sh" "$RETURN_WORKFLOW" > "$BATS_TEST_TMPDIR/outline.txt"
  run diff -u "$BATS_TEST_DIRNAME/return-outline.txt" "$BATS_TEST_TMPDIR/outline.txt"
  if [[ "$status" -ne 0 ]]; then
    fail "return.yml differs from its outline. After an intended change run, in bash (on Windows in Git Bash):
bash .github/tests/workflow-outline.sh .github/workflows/return.yml > .github/tests/return-outline.txt
$output"
  fi
}

@test "a return deploys and moves the tag with the same steps, limits and address as the job Deploy to Render" {
  local name
  # part_of <workflow> <job> <first line> <next line>: the lines of a job from the first one up to the next one, without comments.
  part_of() { sed -n "/^  $2:\$/,/^  [a-z-]*:\$/p" "$1" | grep -v '^ *#' | sed -n "/^$3\$/,/^$4/p" | sed '$d'; }
  for name in 'Deploy the image on Render and wait for the new version|Set the tag develop' 'Set the tag develop on the deployed image|Write the results'; do
    refute [ -z "$(part_of "$WORKFLOW" deploy "      - name: ${name%|*}" "      - name: ${name#*|}")" ]
    # The one difference: a return asks Render also when the server already names the version.
    assert_equal "$(part_of "$RETURN_WORKFLOW" return "      - name: ${name%|*}" "      - name: ${name#*|}")" \
      "$(part_of "$WORKFLOW" deploy "      - name: ${name%|*}" "      - name: ${name#*|}" | sed 's/^          DEPLOY_HOOK: /          ASK_ALWAYS: true\n&/')"
  done
  # The summary reads the same results of the same steps, and before them the two about the migrations.
  assert_equal "$(part_of "$RETURN_WORKFLOW" return '      - name: Write the results.*' '        run: ')" "$(part_of "$WORKFLOW" deploy '      - name: Write the results.*' '        run: ' \
    | sed 's/^        env:$/&\n          MIGRATIONS: ${{ steps.choose.outputs.migrations }}\n          KEEP_MIGRATIONS: ${{ inputs.keep-migrations }}/')"
  # These values name the steps by their ids, and GitHub gives an empty value for a step that is not there.
  assert_equal "$(sed -n '/^  return:$/,$s/^        id: //p' "$RETURN_WORKFLOW")" "$(sed -n '/^  deploy:$/,$s/^        id: //p' "$WORKFLOW")"
  # Each job of the group waits for its turn. With one place to wait a return that is refused then would cancel the deployment that waited there.
  assert_equal "$(part_of "$RETURN_WORKFLOW" return '    concurrency:' '    runs-on:')" $'    concurrency:\n      group: deploy-develop\n      cancel-in-progress: false\n      queue: max'
  # The group of the deployments, the environment, the limit of time, the rights, the registry and the address of the server.
  refute [ -z "$(part_of "$WORKFLOW" deploy '    concurrency:' '    steps:')" ]
  assert_equal "$(part_of "$RETURN_WORKFLOW" return '    concurrency:' '    steps:')" "$(part_of "$WORKFLOW" deploy '    concurrency:' '    steps:')"
}
