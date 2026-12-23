#!/usr/bin/env bats
# The parts of the broken copies: together they try every copy once. A fake bats answers at once, so no copy is really tested here.

setup() {
  load helpers
  export REPORTS="$BATS_TEST_TMPDIR/reports"
  mkdir -p "$REPORTS" "$BATS_TEST_TMPDIR/bin"
  local file
  for file in "$BATS_TEST_DIRNAME"/*.bats; do
    echo "<testsuite name=\"$(basename "$file")\" tests=\"9\" failures=\"0\" errors=\"0\" skipped=\"0\" time=\"1\">"
  done > "$REPORTS/report.xml"
  unset PART PARTS GITHUB_OUTPUT
}

# every_copy <ok or not ok>: the answer of the fake bats about every copy.
every_copy() {
  printf '#!/usr/bin/env bash\nprintf "1..1\\n%s 1 a test\\n"\n' "$1" > "$BATS_TEST_TMPDIR/bin/bats"
  chmod +x "$BATS_TEST_TMPDIR/bin/bats"
}

# try <part> <parts>: the copies of one part.
try() { run env "PART=$1" "PARTS=$2" "GITHUB_OUTPUT=$BATS_TEST_TMPDIR/output-$1" "PATH=$BATS_TEST_TMPDIR/bin:$PATH" bash "$BATS_TEST_DIRNAME/broken-copies.sh"; }

names() { sed -n "s/^Broken copy '\(.*\)': caught\. .*/\1/p" <<< "$output"; }

@test "the three parts together try every copy of the list once, and each says how many it has tried" {
  local part all tried='' count=0
  every_copy 'not ok'
  # Every copy of the list starts with the word breaks at the beginning of its line.
  all=$(sed -n 's/^breaks "\([^"]*\)" .*/\1/p' "$BATS_TEST_DIRNAME/broken-copies.sh" | sort)
  for part in 1 2 3; do
    try "$part" 3
    assert_success
    assert_line "This is the part $part of 3; the copies of all parts: $(wc -l <<< "$all")."
    assert_line "Broken copies caught by the tests: $(names | wc -l) of $(names | wc -l)."
    assert_equal "$(cat "$BATS_TEST_TMPDIR/output-$part")" "$(printf 'part=%s of 3\ncopies=%s\ncaught=%s\nunchecked=0' "$part" "$(names | wc -l)" "$(names | wc -l)")"
    # No machine gets much more work than another one.
    assert [ "$(($(names | wc -l) * 3 - $(wc -l <<< "$all")))" -lt 3 ]
    tried+=$(names)$'\n'
    count=$((count + $(names | wc -l)))
  done
  assert_equal "$(sed '/^$/d' <<< "$tried" | sort)" "$all"
  assert_equal "$count" "$(wc -l <<< "$all")"
}

@test "a part fails when the tests miss one of its copies" {
  every_copy ok
  try 3 3
  assert_failure 1
  assert_line --regexp '^Broken copies caught by the tests: 0 of [1-9][0-9]*\.$'
}

@test "a part that does not exist stops the step before any copy is tried" {
  every_copy 'not ok'
  for wrong in '0 3' '4 3' ' 3' '1 ' 'one 3' '1 three' '-1 3'; do
    try "${wrong% *}" "${wrong#* }"
    assert_failure 1
    assert_output "The part '${wrong% *}' of '${wrong#* }' does not exist, so the broken copies are not tried."
  done
}
