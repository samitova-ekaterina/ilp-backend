#!/usr/bin/env bats
# The rows of the summary about the new issues, the critical vulnerabilities and the broken copies.

setup() {
  load helpers
  unset BUILD CHECK WAITED LANGUAGES REMOVED ANALYSIS NEW_ISSUES ISSUES CRITICAL VULNERABILITIES LIBRARIES LICENCES COPIES CAUGHT UNCHECKED PART
  cd "$BATS_TEST_TMPDIR" || return 1
}

row() { java "$RUN_SUMMARY" "$1" 2> /dev/null | grep -F "| $2 |"; }

@test "the new issues: none, their number, not read, cancelled, not run" {
  name="New issues in the pull request: SonarQube Cloud"
  assert_equal "$(ANALYSIS=success NEW_ISSUES=success ISSUES=0 row tests "$name")" "| $name | none |"
  assert_equal "$(ANALYSIS=failure NEW_ISSUES=success ISSUES=0 row tests "$name")" "| $name | none in the last analysis that the service has |"
  assert_equal "$(ANALYSIS=failure NEW_ISSUES=failure ISSUES=2 row tests "$name")" "| $name | 2 in the last analysis that the service has, see the log |"
  assert_equal "$(ANALYSIS=success NEW_ISSUES=failure ISSUES=2 row tests "$name")" "| $name | 2, see the log |"
  assert_equal "$(ANALYSIS=success NEW_ISSUES=failure ISSUES='at least 3' row tests "$name")" "| $name | at least 3, see the log |"
  # GitHub gives an output that was not written as an empty value.
  assert_equal "$(ANALYSIS=success NEW_ISSUES=failure ISSUES='' row tests "$name")" "| $name | not read: the log says why |"
  assert_equal "$(NEW_ISSUES=cancelled row tests "$name")" "| $name | cancelled |"
  assert_equal "$(NEW_ISSUES=skipped row tests "$name")" "| $name | not run |"
}

@test "the critical vulnerabilities: the number alone, with the names, no report" {
  name="Critical vulnerabilities"
  assert_equal "$(CRITICAL=0 row libraries "$name")" "| $name | 0 |"
  assert_equal "$(CRITICAL=1 VULNERABILITIES='CVE-1: a:b 1, fixed in 2' row libraries "$name")" "| $name | 1: CVE-1: a:b 1, fixed in 2 |"
  assert_equal "$(row libraries "$name")" "| $name | no report |"
}

# local_rows: the results of the four rows of the local environment.
local_rows() { java "$RUN_SUMMARY" local-environment 2> /dev/null | tail -n +3 | sed 's/.* | \(.*\) |$/\1/'; }

@test "the local environment: a right answer, a wrong one, a set that did not start, was not removed or not reached" {
  assert_equal "$(BUILD=success CHECK=success WAITED=27 LANGUAGES=2 REMOVED=true local_rows)" $'passed\nhealthy after 27 s\n2 languages\nremoved with its data'
  assert_equal "$(BUILD=success CHECK=failure WAITED=27 REMOVED=true local_rows)" $'passed\nhealthy after 27 s\nnot the expected one: the log says why\nremoved with its data'
  assert_equal "$(BUILD=success CHECK=failure REMOVED=true local_rows)" $'passed\nfailed\nnot asked\nremoved with its data'
  assert_equal "$(BUILD=success CHECK=failure WAITED=27 LANGUAGES=2 REMOVED='' local_rows)" $'passed\nhealthy after 27 s\n2 languages\nnot confirmed: the log says why'
  assert_equal "$(BUILD=failure CHECK=skipped local_rows)" $'failed\nnot run\nnot asked\nnot run'
  assert_equal "$(BUILD=success CHECK=cancelled local_rows)" $'passed\ncancelled\nnot asked\ncancelled'
  assert_equal "$(BUILD=success CHECK=cancelled WAITED=27 local_rows)" $'passed\nhealthy after 27 s\ncancelled\ncancelled'
}

@test "the local environment: a result that got lost is not called passed and fails the step" {
  local lost="the result is missing"
  assert_equal "$(BUILD=success CHECK=success local_rows)" "passed"$'\n'"$lost"$'\n'"$lost"$'\n'"$lost"
  assert_equal "$(BUILD=success CHECK=success LANGUAGES=2 REMOVED=true local_rows)" "passed"$'\n'"$lost"$'\n2 languages\nremoved with its data'
  assert_equal "$(BUILD=success CHECK=success WAITED=27 REMOVED=true local_rows)" $'passed\nhealthy after 27 s\n'"$lost"$'\nremoved with its data'
  assert_equal "$(BUILD=success CHECK=success WAITED=27 LANGUAGES=2 local_rows)" $'passed\nhealthy after 27 s\n2 languages\n'"$lost"
  BUILD=success CHECK=success WAITED=27 LANGUAGES=2 run java "$RUN_SUMMARY" local-environment
  assert_failure
  BUILD=success CHECK=success WAITED=27 LANGUAGES=2 REMOVED=true run java "$RUN_SUMMARY" local-environment
  assert_success
}

@test "the broken copies: of one part, without parts, not checked, no report" {
  name="Broken copies of the steps caught by the tests"
  assert_equal "$(COPIES=48 CAUGHT=48 UNCHECKED=0 PART='2 of 3' row pipeline-steps "$name")" "| $name | 48 of 48 in the part 2 of 3 |"
  assert_equal "$(COPIES=144 CAUGHT=144 UNCHECKED=0 row pipeline-steps "$name")" "| $name | 144 of 144 |"
  assert_equal "$(COPIES=48 CAUGHT=46 UNCHECKED=1 PART='2 of 3' row pipeline-steps "$name")" "| $name | 46 of 48 in the part 2 of 3; not checked: 1, the log says why |"
  assert_equal "$(PART='' row pipeline-steps "$name")" "| $name | no report |"
}
