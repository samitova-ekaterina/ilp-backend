#!/usr/bin/env bats
# The choice of the jobs: the script that reads the changed files, on a real git repository in the folder of the test.

setup() {
  load helpers
  # No settings of the machine: the repository of the test is the same everywhere.
  export GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_NOSYSTEM=1
  export GIT_AUTHOR_NAME=test GIT_AUTHOR_EMAIL=test@example.com GIT_COMMITTER_NAME=test GIT_COMMITTER_EMAIL=test@example.com
  git init --quiet --initial-branch=develop "$BATS_TEST_TMPDIR/repo"
  cd "$BATS_TEST_TMPDIR/repo" || return 1
  change src/Main.java README.md docs/pipeline.md
  export GITHUB_OUTPUT="$BATS_TEST_TMPDIR/step-output"
  touch "$GITHUB_OUTPUT"
  export GITHUB_EVENT_NAME=push GITHUB_REF_TYPE=branch
  unset GITHUB_SHA PUSH_BEFORE REQUEST_BASE REQUEST_HEAD
}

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

# push_from <head before the push>: runs the script for a push of the current head.
push_from() {
  export PUSH_BEFORE="$1" GITHUB_SHA
  GITHUB_SHA=$(git rev-parse HEAD)
  run bash "$CHANGED_FILES"
}

# request_into <head of the target branch>: runs the script for a pull request of the current head.
request_into() {
  export GITHUB_EVENT_NAME=pull_request REQUEST_BASE="$1" REQUEST_HEAD
  REQUEST_HEAD=$(git rev-parse HEAD)
  run bash "$CHANGED_FILES"
}

# decision <true or false> <reason>: everything the script wrote to the step output.
decision() {
  assert_equal "$(cat "$GITHUB_OUTPUT")" "$(printf 'markdown-only=%s\nreason=%s' "$1" "$2")"
}

@test "a push of only .md files skips the checks of the code and lists the files in the log" {
  before=$(git rev-parse HEAD)
  change README.md "docs/new notes.md"
  push_from "$before"
  assert_success
  decision true "only .md files changed: 2"
  assert_line "  README.md"
  assert_line '  docs/new\ notes.md'
}

@test "a command that fails without a word is named, and no decision is written" {
  PUSH_BEFORE=$(git rev-parse HEAD)
  change README.md
  GITHUB_SHA=$(git rev-parse HEAD)
  export PUSH_BEFORE GITHUB_SHA
  run_failing mktemp 1 '*' "$CHANGED_FILES"
  assert_named changed-files.sh
  assert_equal "$(cat "$GITHUB_OUTPUT")" ""
}

@test "a push of a .md file together with code runs the checks of the code" {
  before=$(git rev-parse HEAD)
  change README.md src/Main.java
  push_from "$before"
  assert_success
  decision false "1 of 2 changed files are not .md files"
}

@test "a push of several commits is read as a whole" {
  before=$(git rev-parse HEAD)
  change src/Main.java
  change README.md
  push_from "$before"
  assert_success
  decision false "1 of 2 changed files are not .md files"
}

@test "a removed code file runs the checks of the code" {
  before=$(git rev-parse HEAD)
  git rm --quiet src/Main.java
  git commit --quiet --message remove
  push_from "$before"
  assert_success
  decision false "1 of 1 changed files are not .md files"
}

@test "a removed .md file is a change of the text only" {
  before=$(git rev-parse HEAD)
  git rm --quiet docs/pipeline.md
  git commit --quiet --message remove
  push_from "$before"
  assert_success
  decision true "only .md files changed: 1"
}

@test "a code file moved to a .md name runs the checks of the code: both names count" {
  before=$(git rev-parse HEAD)
  git mv src/Main.java docs/Main.md
  git commit --quiet --message move
  push_from "$before"
  assert_success
  decision false "1 of 2 changed files are not .md files"
}

@test "the ending .md counts only in lower case" {
  before=$(git rev-parse HEAD)
  change docs/NOTES.MD
  push_from "$before"
  assert_success
  decision false "1 of 1 changed files are not .md files"
}

@test "a name that holds .md only inside runs the checks of the code" {
  before=$(git rev-parse HEAD)
  change notes.md.txt docs.md/plan
  push_from "$before"
  assert_success
  decision false "2 of 2 changed files are not .md files"
}

@test "a name with letters of another alphabet and spaces is read as it is" {
  before=$(git rev-parse HEAD)
  change "docs/Заметки к плану.md"
  push_from "$before"
  assert_success
  decision true "only .md files changed: 1"
}

@test "a name with a line break cannot start a line of its own in the log" {
  before=$(git rev-parse HEAD)
  change $'docs/a\n::warning::b.md'
  push_from "$before"
  assert_success
  decision true "only .md files changed: 1"
  refute_line --regexp '^::warning::'
}

@test "a commit without changed files runs the checks of the code" {
  before=$(git rev-parse HEAD)
  git commit --quiet --allow-empty --message empty
  push_from "$before"
  assert_success
  decision false "no file changed"
}

@test "a new branch runs the checks of the code" {
  change README.md
  push_from 0000000000000000000000000000000000000000
  assert_success
  decision false "a new branch was pushed"
}

@test "a push after the branch was rewritten runs the checks of the code" {
  change README.md
  push_from 1111111111111111111111111111111111111111
  assert_success
  decision false "the commit before the push is not in the history of this run"
}

@test "a pushed tag runs the checks of the code, also when only .md files changed" {
  before=$(git rev-parse HEAD)
  change README.md
  export GITHUB_REF_TYPE=tag
  push_from "$before"
  assert_success
  decision false "a tag was pushed"
}

@test "a run started by hand runs the checks of the code" {
  export GITHUB_EVENT_NAME=workflow_dispatch
  run bash "$CHANGED_FILES"
  assert_success
  decision false "the run was started by hand"
}

@test "a run started by another event runs the checks of the code" {
  export GITHUB_EVENT_NAME=schedule
  run bash "$CHANGED_FILES"
  assert_success
  decision false "the run was started by the event schedule"
}

@test "a pull request of only .md files skips the checks of the code, also when the target branch has new code" {
  git switch --quiet --create feature
  change docs/pipeline.md
  git switch --quiet develop
  change src/Main.java
  target=$(git rev-parse HEAD)
  git switch --quiet feature
  request_into "$target"
  assert_success
  decision true "only .md files changed: 1"
}

@test "a pull request with code runs the checks of the code" {
  target=$(git rev-parse HEAD)
  git switch --quiet --create feature
  change README.md
  change src/Main.java
  request_into "$target"
  assert_success
  decision false "1 of 2 changed files are not .md files"
}

@test "a pull request whose target commit is not in the history runs the checks of the code" {
  git switch --quiet --create feature
  change README.md
  request_into 1111111111111111111111111111111111111111
  assert_success
  decision false "the commit of the target branch is not in the history of this run"
}

@test "a pull request without a commit in common with the target runs the checks of the code" {
  target=$(git rev-parse HEAD)
  git switch --quiet --orphan feature
  change README.md
  request_into "$target"
  assert_success
  decision false "git could not list the changed files"
}
