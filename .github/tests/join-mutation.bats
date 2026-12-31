#!/usr/bin/env bats
# The program that joins the reports of the parts of the mutation tests, with reports written the way PIT writes them.

# Compiled once: each start from the source would compile it again.
setup_file() {
  load helpers
  javac -d "$BATS_FILE_TMPDIR" "$JOIN_MUTATION"
}

setup() {
  load helpers
  JOIN=(java -XX:TieredStopAtLevel=1 -cp "$BATS_FILE_TMPDIR" JoinMutation)
  export REPORTS="$BATS_TEST_TMPDIR/mutation-parts" JOINED="$BATS_TEST_TMPDIR/pitest" PARTS=3
}

# mutant <status> <class>: one mutant of a report; the signs that XML and the shell read in their own way are those of a real one.
mutant() {
  local detected=true
  if [[ "$1" = SURVIVED || "$1" = NO_COVERAGE ]]; then detected=false; fi
  echo "<mutation detected='$detected' status='$1' numberOfTestsRun='2'><sourceFile>A.java</sourceFile><mutatedClass>ilp.$2</mutatedClass><mutatedMethod>&lt;init&gt;</mutatedMethod><description>removed call to java/util/List::add \$1</description></mutation>"
}

# part <number> [<status> <class>]...: the report of one part and a page to read.
part() {
  local folder="$REPORTS/mutation-part-$1"
  shift
  mkdir -p "$folder/ilp"
  echo "page of $1 $2" > "$folder/ilp/A.java.html"
  {
    echo '<?xml version="1.0" encoding="UTF-8"?>'
    echo '<mutations partial="true">'
    while [[ $# -gt 0 ]]; do mutant "$1" "$2"; shift 2; done
    echo '</mutations>'
  } > "$folder/mutations.xml"
}

three_parts() {
  part 1 KILLED "Reader" KILLED "Reader\$Page"
  part 2 KILLED "Parser" SURVIVED "Parser"
  part 3 KILLED "Accounts" TIMED_OUT "Groups"
}

# refused <message>: the job stops with this message, and there is no report that could be taken for the one of all the parts.
refused() {
  assert_failure 1
  assert_output "$1"
  assert [ ! -e "$JOINED" ]
}

@test "the pipeline starts it from the source, without a build" {
  three_parts
  run java "$JOIN_MUTATION"
  assert_success
  assert_line "Mutants detected by the tests in the 3 parts together: 5 of 6."
}

@test "the joined report has every mutant of every part once, and the pages of each part are next to it without its own report" {
  local part
  three_parts
  run "${JOIN[@]}"
  assert_success
  assert_output "Mutants detected by the tests in the 3 parts together: 5 of 6."
  # Only the signs around the values and the order of the values are other than those of PIT.
  assert_equal "$(tail -n +2 "$JOINED/mutations.xml")" "$(
    for part in 1 2 3; do
      sed -n "s/^<mutation detected='\([a-z]*\)' status='\([A-Z_]*\)' numberOfTestsRun='2'>/<mutation detected=\"\1\" numberOfTestsRun=\"2\" status=\"\2\">/p" "$REPORTS/mutation-part-$part/mutations.xml"
    done
    echo '</mutations>'
  )"
  assert_equal "$(cd "$JOINED" && find . -type f | sort)" "$(printf '%s\n' ./mutation-part-{1,2,3}/ilp/A.java.html ./mutations.xml)"
  assert_equal "$(cat "$JOINED/mutation-part-2/ilp/A.java.html")" "page of KILLED Parser"
}

@test "the threshold is for all the parts together: 80 % passes, a little less does not, and the report is there also then" {
  local number mutants=()
  part 1 SURVIVED Reader
  part 2 KILLED Parser TIMED_OUT Printer
  part 3 KILLED Accounts MEMORY_ERROR Groups
  run "${JOIN[@]}"
  assert_success
  assert_output "Mutants detected by the tests in the 3 parts together: 4 of 5."
  # 159 of 200 are 79.5 %.
  for ((number = 1; number <= 197; number++)); do
    if ((number <= 157)); then mutants+=(KILLED Accounts); else mutants+=(NO_COVERAGE Accounts); fi
  done
  part 3 "${mutants[@]}"
  run "${JOIN[@]}"
  assert_failure 1
  assert_output $'Mutants detected by the tests in the 3 parts together: 159 of 200.\nThat is less than 80 %.'
  assert_equal "$(grep -c '^<mutation ' "$JOINED/mutations.xml")" 200
}

@test "the mutants are counted as XML: the lines, the signs around the values and the order of them do not matter" {
  local report="$REPORTS/mutation-part-2/mutations.xml"
  part 1 KILLED Reader
  part 2 KILLED Parser SURVIVED Printer
  part 3 KILLED Accounts
  # All on one line; then the other way round.
  tr -d '\n' < "$report" > "$report.new"
  mv "$report.new" "$report"
  run "${JOIN[@]}"
  assert_failure 1
  assert_line "Mutants detected by the tests in the 3 parts together: 3 of 4."
  part 2 SURVIVED Printer KILLED Parser
  tr '\n' ' ' < "$report" | tr "'" '"' > "$report.new"
  mv "$report.new" "$report"
  run "${JOIN[@]}"
  assert_failure 1
  assert_line "Mutants detected by the tests in the 3 parts together: 3 of 4."
}

@test "the summary of the run shows the numbers that are compared with the threshold" {
  three_parts
  JOINED="$BATS_TEST_TMPDIR/build/reports/pitest" run "${JOIN[@]}"
  assert_success
  assert_output "Mutants detected by the tests in the 3 parts together: 5 of 6."
  cd "$BATS_TEST_TMPDIR"
  MUTATION=success run java "$RUN_SUMMARY" mutation
  assert_success
  assert_line "| Mutants detected by the tests | 5 of 6 |"
}

@test "nothing of an earlier start stays: neither its report nor its pages, also when there is no new report" {
  three_parts
  echo "page of a class that is gone at the next start" > "$REPORTS/mutation-part-2/ilp/Parser.java.html"
  run "${JOIN[@]}"
  assert_success
  assert [ -e "$JOINED/mutation-part-2/ilp/Parser.java.html" ]
  touch "$JOINED/not-of-this-program"
  rm "$REPORTS/mutation-part-2/ilp/Parser.java.html"
  part 2 KILLED Printer
  run "${JOIN[@]}"
  assert_success
  assert_output "Mutants detected by the tests in the 3 parts together: 5 of 5."
  assert_equal "$(grep -c '^<mutation ' "$JOINED/mutations.xml")" 5
  assert_equal "$(cat "$JOINED/mutation-part-2/ilp/A.java.html")" "page of KILLED Printer"
  assert_equal "$(cd "$JOINED" && find . -type f | sort)" "$(printf '%s\n' ./mutation-part-{1,2,3}/ilp/A.java.html ./mutations.xml ./not-of-this-program)"
  rm "$REPORTS/mutation-part-2/mutations.xml"
  run "${JOIN[@]}"
  assert_failure 1
  assert_equal "$(ls "$JOINED")" not-of-this-program
}

@test "the folder of the result may have a space and signs that an address writes in another way in its name" {
  local folder="$BATS_TEST_TMPDIR/the results, 100% #3"
  three_parts
  JOINED="$folder" run "${JOIN[@]}"
  assert_success
  assert_equal "$(grep -c '^<mutation ' "$folder/mutations.xml")" 6
}

@test "the result may not lie among the reports: they would be removed before they are read" {
  three_parts
  JOINED="$REPORTS" run "${JOIN[@]}"
  assert_failure 1
  assert_output "JOINED may not lie in REPORTS: the reports would be removed before they are read."
  assert_equal "$(find "$REPORTS" -name mutations.xml | wc -l)" 3
}

@test "a report that could not be written to its end does not get the name of the report" {
  three_parts
  # A folder in the place of the file: the writing breaks off, as on a full disk.
  mkdir -p "$JOINED/mutations.xml.unfinished"
  run "${JOIN[@]}"
  assert_failure 1
  assert [ ! -e "$JOINED/mutations.xml" ]
}

@test "a part without a report is named, and nothing is joined" {
  three_parts
  rm "$REPORTS/mutation-part-3/mutations.xml"
  run "${JOIN[@]}"
  refused "There is no report of mutation-part-3, so the classes of this part are not checked."
  rm -r "$REPORTS/mutation-part-2"
  run "${JOIN[@]}"
  refused "There is no report of mutation-part-2, so the classes of this part are not checked."
  rm -r "$REPORTS"
  run "${JOIN[@]}"
  refused "There is no report of mutation-part-1, so the classes of this part are not checked."
}

@test "a report that is damaged is not counted, wherever the damage is" {
  local report="$REPORTS/mutation-part-2/mutations.xml" change
  # The start, the root, a mutant and the end; a file of another kind and an empty one.
  for change in '1s/version="1.0"/version="1/' '2d' '3s/<\/mutation>$//' '3s/<mutatedClass>/<mutated/' '$d' '$a more' '2i <!DOCTYPE mutations>' 'd'; do
    three_parts
    sed -i "$change" "$report"
    run "${JOIN[@]}"
    assert_failure 1
    assert_output --partial "The report of mutation-part-2 is damaged: "
    assert [ ! -e "$JOINED" ]
  done
}

@test "a report with something else than mutants with a result and a class is not counted" {
  local report="$REPORTS/mutation-part-2/mutations.xml" change
  # No mutant; another root, element or text; no result or an unknown one; no class, an empty one or two of them.
  for change in '3,4d' '2s/mutations/results/; $s/mutations/results/' '3s/<mutation /<other /; 3s/<\/mutation>/<\/other>/' '3s/$/more/' \
    "3s/detected='true' //" "3s/detected='true'/detected='yes'/" \
    '3s/<mutatedClass>.*<\/mutatedClass>//' '3s/<mutatedClass>.*<\/mutatedClass>/<mutatedClass> <\/mutatedClass>/' '3s/<mutatedClass>.*<\/mutatedClass>/&&/'; do
    three_parts
    sed -i "$change" "$report"
    run "${JOIN[@]}"
    refused "The report of mutation-part-2 has no mutants or something else than mutants with a result and a class."
  done
}

@test "a report whose mutants could be counted in two ways is not counted" {
  local report="$REPORTS/mutation-part-2/mutations.xml" class='<mutatedClass>ilp.Parser<\/mutatedClass>' mutant
  # A mutant inside another one, also with a prefix; a result with a prefix; a class in another element, and one with an element in its name.
  for mutant in "<mutation detected='true'><mutation detected='false'>$class<\/mutation><\/mutation>" \
    "<mutation detected='true'>$class<note><mutation detected='false'\/><\/note><\/mutation>" \
    "<mutation detected='true'>$class<m:mutation detected='false'\/><\/mutation>" \
    "<mutation m:detected='false' detected='true'>$class<\/mutation>" \
    "<mutation detected='true'><note>$class<\/note><\/mutation>" \
    "<mutation detected='true'><mutatedClass>ilp.<b>Parser<\/b><\/mutatedClass><\/mutation>"; do
    three_parts
    sed -i "2s/ partial/ xmlns:m='urn:m' partial/; 3s/.*/$mutant/" "$report"
    run "${JOIN[@]}"
    refused "The report of mutation-part-2 has no mutants or something else than mutants with a result and a class."
  done
}

@test "a class that is in two parts stops the job: its mutants would be counted twice" {
  three_parts
  part 3 KILLED Accounts KILLED "Reader\$Page" KILLED Groups
  run "${JOIN[@]}"
  refused "The mutants of ilp.Reader\$Page are in mutation-part-1 and in mutation-part-3 and would be counted twice."
  # The spaces around a name do not make it another class.
  sed -i 's/>ilp\.Reader\$Page</> ilp.Reader$Page </' "$REPORTS/mutation-part-3/mutations.xml"
  run "${JOIN[@]}"
  refused "The mutants of ilp.Reader\$Page are in mutation-part-1 and in mutation-part-3 and would be counted twice."
}

@test "a report of a part that the job does not wait for is not left out without a word, whatever its number is" {
  local other
  for other in 4 5 0 03; do
    three_parts
    part "$other" KILLED Printer
    run "${JOIN[@]}"
    refused "The report would leave out mutation-part-$other: the parts are mutation-part-1, mutation-part-2, mutation-part-3."
    rm -r "$REPORTS"
  done
}

@test "the job does not begin without the number of the parts" {
  local wrong
  three_parts
  for wrong in '' 0 three '3 '; do
    PARTS="$wrong" run "${JOIN[@]}"
    refused "The number of the parts of the mutation tests is not given."
  done
}
