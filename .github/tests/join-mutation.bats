#!/usr/bin/env bats
# The script that joins the reports of the parts of the mutation tests, with reports written the way PIT writes them.

setup() {
  load helpers
  export FOLDER="$BATS_TEST_TMPDIR/pitest" PARTS=3
}

# mutant <true or false> <class>: one line of a report; the signs that XML and the shell read in their own way are those of a real one.
mutant() {
  echo "<mutation detected='$1' status='KILLED' numberOfTestsRun='2'><sourceFile>A.java</sourceFile><mutatedClass>ilp.$2</mutatedClass><mutatedMethod>&lt;init&gt;</mutatedMethod><description>removed call to java/util/List::add \$1</description></mutation>"
}

# part <number> [<true or false> <class>]...: the report of one part.
part() {
  local report="$FOLDER/mutation-part-$1/mutations.xml"
  shift
  mkdir -p "$(dirname "$report")"
  {
    echo '<?xml version="1.0" encoding="UTF-8"?>'
    echo '<mutations partial="true">'
    while [[ $# -gt 0 ]]; do mutant "$1" "$2"; shift 2; done
    echo '</mutations>'
  } > "$report"
}

three_parts() {
  part 1 true "Reader" true "Reader\$Page"
  part 2 true "Parser" false "Parser"
  part 3 true "Accounts" true "Groups"
}

@test "the joined report has every mutant of every part once and as it was" {
  three_parts
  run bash "$JOIN_MUTATION"
  assert_success
  assert_output "Mutants detected by the tests in the 3 parts together: 5 of 6."
  assert_equal "$(cat "$FOLDER/mutations.xml")" "$(
    echo '<?xml version="1.0" encoding="UTF-8"?>'
    echo '<mutations partial="true">'
    mutant true Reader; mutant true "Reader\$Page"; mutant true Parser; mutant false Parser; mutant true Accounts; mutant true Groups
    echo '</mutations>'
  )"
}

@test "the threshold is for all the parts together: 80 % passes, a little less does not, and the report is there also then" {
  local number mutants=()
  part 1 false Reader
  part 2 true Parser true Printer
  part 3 true Accounts true Groups
  run bash "$JOIN_MUTATION"
  assert_success
  assert_line "Mutants detected by the tests in the 3 parts together: 4 of 5."
  # 159 of 200 are 79.5 %.
  for ((number = 1; number <= 195; number++)); do
    if ((number <= 155)); then mutants+=(true Accounts); else mutants+=(false Accounts); fi
  done
  part 3 "${mutants[@]}"
  part 2 true Parser true Printer true Parser true Printer
  rm "$FOLDER/mutations.xml"
  run bash "$JOIN_MUTATION"
  assert_failure 1
  assert_line "Mutants detected by the tests in the 3 parts together: 159 of 200."
  assert_line "That is less than 80 %."
  assert_equal "$(grep -c '^<mutation ' "$FOLDER/mutations.xml")" 200
}

@test "a part without a report is named, and nothing is joined, also when another report lies in the folder already" {
  three_parts
  cp "$FOLDER/mutation-part-1/mutations.xml" "$FOLDER/mutations.xml"
  : > "$FOLDER/mutation-part-3/mutations.xml"
  run bash "$JOIN_MUTATION"
  assert_failure 1
  assert_output "The part 3 of 3 has left no report, so the classes of this part are not checked."
  rm -r "$FOLDER/mutation-part-2"
  run bash "$JOIN_MUTATION"
  assert_failure 1
  assert_output "The part 2 of 3 has left no report, so the classes of this part are not checked."
  assert [ ! -e "$FOLDER/mutations.xml" ]
}

@test "a report that was cut, has no mutants or looks otherwise is not counted" {
  local report="$FOLDER/mutation-part-2/mutations.xml" change
  # shellcheck disable=SC2016 # the dollar signs are those of sed
  for change in '$d' '1d' '2d' '3,4d' '3s/^<mutation /<other /' '3s/<\/mutation>$//' '4{G;}' '$a <mutation detected='"'true'"'></mutation>'; do
    three_parts
    sed -i "$change" "$report"
    run bash "$JOIN_MUTATION"
    assert_failure 1
    assert_output "The report of the part 2 of 3 is damaged or has no mutants in it."
    assert [ ! -e "$FOLDER/mutations.xml" ]
  done
}

@test "a class that is in two parts stops the step: its mutants would be counted twice" {
  three_parts
  part 3 true Accounts true "Reader\$Page" true Groups
  run bash "$JOIN_MUTATION"
  assert_failure 1
  assert_output $'The mutants of these classes are in more than one part and would be counted twice:\nilp.Reader$Page'
}

@test "a part more than the step waits for is not left out without a word" {
  three_parts
  PARTS=2 run bash "$JOIN_MUTATION"
  assert_failure 1
  assert_output "There are more than 2 parts of the mutation tests, and the report would leave the others out."
}

@test "the step does not begin without the number of the parts" {
  local wrong
  three_parts
  for wrong in '' 0 three '3 '; do
    PARTS="$wrong" run bash "$JOIN_MUTATION"
    assert_failure 1
    assert_output "The number of the parts of the mutation tests is not given."
  done
}
