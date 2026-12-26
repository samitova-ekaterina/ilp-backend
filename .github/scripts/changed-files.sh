#!/usr/bin/env bash
# Reads which files the push or the pull request changes: when every one of them is a .md file, the checks of the code
# are not needed; a manual run, a tag and anything unclear need them. They start when the whole job has passed.
# Writes markdown-only=true or false and the reason to the step output. Tested by the job Pipeline steps: .github/tests/changed-files.bats.
set -eu
# A command can fail without a word; its text goes to the log as it stands here, without the values.
trap 'echo "A command of changed-files.sh failed, in the line $LINENO: $BASH_COMMAND"' ERR

# full <reason>: the checks of the code are needed.
full() {
  echo "The checks of the code are needed: $1."
  {
    echo "markdown-only=false"
    echo "reason=$1"
  } >> "$GITHUB_OUTPUT"
  exit 0
}

case "$GITHUB_EVENT_NAME" in
  pull_request)
    # The files of the request as GitHub shows them: from the commit where its branch left the target branch to its head.
    from="$REQUEST_BASE"
    range="$REQUEST_BASE...$REQUEST_HEAD"
    missing="the commit of the target branch is not in the history of this run"
    ;;
  push)
    if [[ "$GITHUB_REF_TYPE" != branch ]]; then
      full "a tag was pushed"
    fi
    # A new branch had no head before the push: GitHub gives a commit of zeros.
    if [[ "$PUSH_BEFORE" =~ ^0+$ ]]; then
      full "a new branch was pushed"
    fi
    from="$PUSH_BEFORE"
    range="$PUSH_BEFORE..$GITHUB_SHA"
    missing="the commit before the push is not in the history of this run"
    ;;
  workflow_dispatch)
    full "the run was started by hand"
    ;;
  *)
    full "the run was started by the event $GITHUB_EVENT_NAME"
    ;;
esac

# After a rewrite of the branch the head before the push may be gone from the history.
if ! git cat-file -e "$from^{commit}" 2> /dev/null; then
  full "$missing"
fi
list=$(mktemp)
trap 'rm -f "$list" || true' EXIT
# -z gives every name as it is, --no-renames lists both names of a moved file.
if ! git diff --no-renames --name-only -z "$range" > "$list"; then
  full "git could not list the changed files"
fi

all=0
others=0
echo "Changed files:"
while IFS= read -r -d '' path; do
  all=$((all + 1))
  # Printed escaped, so a name cannot start a line of its own in the log.
  printf '  %q\n' "$path"
  # Only names that end in .md in lower case count: README.MD or notes.md.txt mean a full run.
  if [[ "$path" != *.md ]]; then
    others=$((others + 1))
  fi
done < "$list"

if [[ "$all" -eq 0 ]]; then
  full "no file changed"
elif [[ "$others" -gt 0 ]]; then
  full "$others of $all changed files are not .md files"
fi
echo "Only .md files changed: $all. The checks of the code are skipped."
{
  echo "markdown-only=true"
  echo "reason=only .md files changed: $all"
} >> "$GITHUB_OUTPUT"
