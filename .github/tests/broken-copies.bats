#!/usr/bin/env bats
# The script that tries the broken copies: how it deals them out to the machines and what it says when one of them is not caught.
# No real script is broken here: a text that has changed must stop its own copy only, not these tests on every machine.

setup() {
  load helpers
  # The folder of the repository may have a space and an apostrophe in its name.
  stage="$BATS_TEST_TMPDIR/the owner's stage"
  export REPORTS="$BATS_TEST_TMPDIR/reports"
  mkdir -p "$REPORTS/run-rules" "$stage/tests" "$stage/scripts" "$stage/workflows" "$BATS_TEST_TMPDIR/bin"
  touch "$stage/tests/toy.bats" "$stage/scripts/RunSummary.java" "$stage/workflows/checks.yml" "$stage/workflows/send-logs.yml" "$stage/workflows/return.yml" "$stage/../docker-compose.yml" "$stage/../build.gradle"
  echo '<testsuite name="toy.bats" tests="9" failures="0" errors="0" skipped="0" time="1">' > "$REPORTS/run-rules/report.xml"
  unset PART PARTS GITHUB_OUTPUT
}

# declared: the names of the copies in the list of the real script, in its order.
declared() { sed -n 's/^breaks "\([^"]*\)" .*/\1/p' "$BATS_TEST_DIRNAME/broken-copies.sh"; }

# real_list: the script with its own list; every copy is caught at once, and nothing is broken or tested.
real_list() {
  cat > "$BATS_TEST_TMPDIR/caught" << 'CAUGHT'
try_copy() { ends "$1" caught; echo "Broken copy '$2': caught. The first test that failed on it:"; }
CAUGHT
  sed "/^# The list of the copies\.$/r $BATS_TEST_TMPDIR/caught" "$BATS_TEST_DIRNAME/broken-copies.sh" > "$stage/tests/broken-copies.sh"
}

# toy_list <end>...: the script with a short list instead; the case below says what each end is, the fake bats says the others.
toy_list() {
  local number=0 end script text list="$BATS_TEST_TMPDIR/list"
  : > "$list"
  : > "$stage/scripts/toy.sh"
  for end in "$@"; do
    number=$((number + 1))
    script=toy.sh
    text="line-$number."
    case "$end" in
      # Not in the script.
      stale) ;;
      # No text at all.
      empty) text= ;;
      # On two lines.
      double) printf 'line-%s.\nline-%s.\n' "$number" "$number" >> "$stage/scripts/toy.sh" ;;
      # Twice on one line.
      twins) echo "line-$number. || line-$number." >> "$stage/scripts/toy.sh" ;;
      # On two lines of the Compose file that end as in Windows.
      windows)
        script=docker-compose.yml
        printf 'line-%s.\r\nmore-%s.\r\n' "$number" "$number" >> "$stage/../docker-compose.yml"
        text+=$'\n'"more-$number."
        end=caught
        ;;
      # The check cannot even read the script.
      dead) script=missing.sh ;;
      *) echo "line-$number." >> "$stage/scripts/toy.sh" ;;
    esac
    echo "breaks 'copy $number' $script \"\$tests/toy.bats\"\$'\\n'\"\$tests/other.bats\" '$text' '$end'" >> "$list"
  done
  awk -v list="$list" '/^# The end of the list\.$/ { skip = 0 } !skip { print } /^# The list of the copies\.$/ { while ((getline line < list) > 0) print line; skip = 1 }' \
    "$BATS_TEST_DIRNAME/broken-copies.sh" > "$stage/tests/broken-copies.sh"
  # The fake bats finds in the broken script what it has to answer.
  cat > "$BATS_TEST_TMPDIR/bin/bats" << 'FAKE'
#!/usr/bin/env bash
printf '%s\n' "$@" >> "$(dirname "$0")/arguments"
cd "$(dirname "$FIND_IMAGE")" || exit 1
case "$(grep -h -o -x -e caught -e asked -e missed -e closed -e stopped -e unread -e unprepared -e broken -e bare -e unanswered toy.sh docker-compose.yml)" in
  caught) printf "1..3\nok 1 one\nnot ok 2 two\n# (from function \`assert_equal' in file assert_equal.bash, line 40,\n#  in test file toy.bats, line 7)\n" ;;
  asked) printf "1..3\nok 1 one\nnot ok 2 two\n# (from function \`check_fake_commands' in file helpers.bash, line 209,\n#  from function \`teardown' in test file toy.bats, line 5)\n" ;;
  missed) printf '1..2\nok 1 one\nok 2 two\n' && exit 0 ;;
  closed) printf '1..1\nok 1 one\nnot ok 2 teardown_file failed\n' ;;
  stopped) printf '1..2\nok 1 one\n' ;;
  unread) printf '1..1\nnot ok 1 bats-gather-tests\n' ;;
  unprepared) printf "1..3\nok 1 one\nnot ok 2 two\n# (from function \`assert_success' in file assert_success.bash, line 42,\n#  from function \`setup' in test file toy.bats, line 3)\n" ;;
  broken) printf "1..3\nok 1 one\nnot ok 2 two\n# (from function \`fail_later' in test file toy.bats, line 3,\n#  in test file toy.bats, line 7)\n#   \`fail_later one' failed\n" ;;
  bare) printf "1..3\nok 1 one\nnot ok 2 two\n# (in test file toy.bats, line 7)\n#   \`git commit' failed\n" ;;
  unanswered) printf "1..3\nok 1 one\nnot ok 2 two\n# (from function \`assert_equal' in file assert_equal.bash, line 40,\n#  in test file toy.bats, line 7)\n# %s\n" "$NOT_PREPARED" ;;
esac
# The real bats ends so too when a test has failed or has not run.
exit 1
FAKE
  chmod +x "$BATS_TEST_TMPDIR/bin/bats"
  NOT_PREPARED=$(not_prepared "The fake registry has not answered." 2>&1 || true)
  export NOT_PREPARED
}

# try [<part> <parts>]: the copies of one part, or all of them.
try() {
  local share=()
  if [[ $# -gt 0 ]]; then share=("PART=$1" "PARTS=$2"); fi
  rm -f "$BATS_TEST_TMPDIR/output"
  run env "${share[@]}" "GITHUB_OUTPUT=$BATS_TEST_TMPDIR/output" "PATH=$BATS_TEST_TMPDIR/bin:$PATH" bash "$stage/tests/broken-copies.sh"
}

names() { sed -n "s/^Broken copy '\(.*\)': caught\. .*/\1/p" <<< "$output"; }

@test "a file of tests that has passed in any of the three groups counts as passed" {
  local group from=run-rules
  real_list
  for group in fake-commands fake-registry; do
    mv "$REPORTS/$from" "$REPORTS/$group"
    from="$group"
    try 1 3
    assert_success
  done
}

@test "no two copies of the list have the same name" {
  assert [ -n "$(declared)" ]
  assert_equal "$(declared | sort | uniq -d)" ''
}

@test "the eight parts together try every copy of the list once, and each says how many it has tried" {
  local part all tried=''
  real_list
  all=$(declared | wc -l)
  for part in 1 2 3 4 5 6 7 8; do
    try "$part" 8
    assert_success
    assert_line "This is the part $part of 8; the copies of all parts: $all."
    assert_line "Broken copies caught by the tests: $(names | wc -l) of $(names | wc -l)."
    assert_equal "$(cat "$BATS_TEST_TMPDIR/output")" "$(printf 'part=%s of 8\ncopies=%s\ncaught=%s\nunchecked=0' "$part" "$(names | wc -l)" "$(names | wc -l)")"
    # No machine gets much more work than another one.
    assert [ "$(($(names | wc -l) * 8 - all))" -lt 8 ]
    tried+=$(names)$'\n'
  done
  assert_equal "$(sed '/^$/d' <<< "$tried" | sort)" "$(declared | sort)"
}

@test "each file of tests is one argument, also in a folder with a space in its name" {
  toy_list caught
  try
  assert_success
  assert_equal "$(cat "$BATS_TEST_TMPDIR/bin/arguments")" "$(printf '%s\n' --abort --formatter tap "$stage/tests/toy.bats" "$stage/tests/other.bats")"
}

@test "one copy that the tests miss fails its part, also when all the others are caught" {
  toy_list caught missed caught caught
  try 1 2
  assert_success
  try 2 2
  assert_failure 1
  assert_line "Broken copy 'copy 2': NOT CAUGHT, every test passed on it."
  assert_line 'Broken copies caught by the tests: 1 of 2.'
  assert_equal "$(cat "$BATS_TEST_TMPDIR/output")" $'part=2 of 2\ncopies=2\ncaught=1\nunchecked=0'
}

@test "a failure while the tests are closed is not a catch" {
  toy_list caught closed
  try
  assert_failure 1
  assert_line "Broken copy 'copy 2': NOT CAUGHT, every test passed on it."
  assert_line 'Broken copies caught by the tests: 1 of 2.'
}

@test "a file of tests that bats cannot read is not a catch: the copy is not checked" {
  toy_list unread caught
  try
  assert_failure 1
  assert_line --partial "Broken copy 'copy 1': NOT CHECKED, its tests broke off: 0 of 1 passed, and none failed on the copy."
  assert_line 'Broken copies caught by the tests: 1 of 2; not checked: 1.'
}

@test "only a failed comparison is a catch: a test that has failed while it prepared its data leaves the copy not checked" {
  local number
  toy_list caught asked unprepared broken bare unanswered
  try
  assert_failure 1
  for number in 3 4 5 6; do
    assert_line --partial "Broken copy 'copy $number': NOT CHECKED, its tests broke off: 1 of 3 passed, and none failed on the copy."
  done
  assert_line 'Broken copies caught by the tests: 2 of 6; not checked: 4.'
}

@test "the real bats says of a failed comparison and of a failed command what the script looks for" {
  toy_list compared first later
  rm "$BATS_TEST_TMPDIR/bin/bats"
  cp "$BATS_TEST_DIRNAME/helpers.bash" "$stage/tests/helpers.bash"
  # What stands in the broken script decides where the test breaks off: at once, after a test that has passed on it, or not at all.
  cat > "$stage/tests/toy.bats" << 'TOY'
setup() {
  load helpers
  script="$(dirname "$FIND_IMAGE")/toy.sh"
}
prepare() { if grep -q "^$1\$" "$script"; then mkdir "$script/folder"; fi; }
@test "one" { prepare first; run cat "$script"; assert_output --partial line-; }
@test "two" { prepare later; run cat "$script"; refute_output --partial compared; }
TOY
  echo '@test "three" { true; }' > "$stage/tests/other.bats"
  echo '<testsuite name="other.bats" tests="1" failures="0" errors="0" skipped="0" time="1">' >> "$REPORTS/run-rules/report.xml"
  try
  assert_failure 1
  assert_output --partial $'Broken copy \'copy 1\': caught. The first test that failed on it:\n  - two\n'
  assert_line --partial "Broken copy 'copy 2': NOT CHECKED, its tests broke off: 0 of 3 passed, and none failed on the copy."
  assert_line --partial "Broken copy 'copy 3': NOT CHECKED, its tests broke off: 1 of 3 passed, and none failed on the copy."
  assert_line 'Broken copies caught by the tests: 1 of 3; not checked: 2.'
}

@test "a copy is caught by the first test that fails on it: the tests stop there, and the log names this test" {
  toy_list caught
  try
  assert_success
  assert_output --partial $'Broken copy \'copy 1\': caught. The first test that failed on it:\n  - two\n'
}

@test "one copy whose tests broke off before any of them failed fails its part and is counted as not checked" {
  toy_list caught caught stopped
  try
  assert_failure 1
  assert_line --partial "Broken copy 'copy 3': NOT CHECKED, its tests broke off: 1 of 2 passed, and none failed on the copy."
  assert_line 'Broken copies caught by the tests: 2 of 3; not checked: 1.'
  assert_equal "$(cat "$BATS_TEST_TMPDIR/output")" $'part=1 of 1\ncopies=3\ncaught=2\nunchecked=1'
}

@test "a copy whose own check broke off without a word is counted as not checked" {
  toy_list caught dead
  try
  assert_failure 1
  assert_line 'Broken copy number 2: NOT CHECKED, its check broke off.'
  assert_line 'Broken copies caught by the tests: 1 of 2; not checked: 1.'
}

@test "a text that stands in the script twice, on two lines or on one, or that is empty is not broken: it is not known which place is meant" {
  toy_list double caught twins empty
  try
  assert_failure 1
  assert_line "Broken copy 'copy 1': NOT CHECKED, the text to break is not found exactly once in toy.sh; the script has changed, update this copy."
  assert_line "Broken copy 'copy 3': NOT CHECKED, the text to break is not found exactly once in toy.sh; the script has changed, update this copy."
  assert_line "Broken copy 'copy 4': NOT CHECKED, the text to break is not found exactly once in toy.sh; the script has changed, update this copy."
  assert_line 'Broken copies caught by the tests: 1 of 4; not checked: 3.'
}

@test "a text that is not in the script any more stops its own copy only: the other parts are green, the rest of its part is tried" {
  toy_list caught caught stale caught caught caught
  for part in 1 2; do
    try "$part" 3
    assert_success
    assert_line 'Broken copies caught by the tests: 2 of 2.'
  done
  try 3 3
  assert_failure 1
  assert_line --partial "Broken copy 'copy 3': NOT CHECKED, the text to break is not found exactly once in toy.sh"
  assert_line --partial "Broken copy 'copy 6': caught."
  assert_line 'Broken copies caught by the tests: 1 of 2; not checked: 1.'
}

@test "a Compose file whose lines end as in Windows is broken like the scripts, also at a text of two lines" {
  toy_list windows
  try
  assert_success
  assert_line 'Broken copies caught by the tests: 1 of 1.'
}

@test "a part that does not exist stops the step before any copy is tried" {
  toy_list caught
  for wrong in '0 3' '4 3' ' 3' '1 ' 'one 3' '1 three' '-1 3'; do
    try "${wrong% *}" "${wrong#* }"
    assert_failure 1
    assert_output "The part '${wrong% *}' of '${wrong#* }' does not exist, so the broken copies are not tried."
  done
}
