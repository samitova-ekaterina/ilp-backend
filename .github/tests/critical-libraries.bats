#!/usr/bin/env bats
# The reading of the report of Trivy: the number of the libraries and the names of the critical vulnerabilities.

setup() {
  load helpers
  export GITHUB_OUTPUT="$BATS_TEST_TMPDIR/step-output"
  touch "$GITHUB_OUTPUT"
  report="$BATS_TEST_TMPDIR/report.json"
}

# report_with <libraries> [<vulnerability>...]: the report of Trivy.
report_with() {
  local libraries="$1"
  shift
  jq -n --argjson libraries "$libraries" --argjson found "[$(IFS=,; echo "$*")]" \
    '{Results: [{Packages: [range($libraries) | {Name: "library-\(.)"}]} + (if $found == [] then {} else {Vulnerabilities: $found} end)]}' > "$report"
}

tomcat='{"VulnerabilityID":"CVE-2026-118028","PkgName":"org.apache.tomcat.embed:tomcat-embed-core","InstalledVersion":"11.0.27","FixedVersion":"11.0.29, 10.1.62"}'

@test "no critical vulnerability: the check passes" {
  report_with 113
  run bash "$CRITICAL_LIBRARIES" "$report"
  assert_success
  assert_output "Libraries read by Trivy: 113. Critical vulnerabilities: 0."
  assert_equal "$(step_output)" "$(printf 'libraries=113\ncritical=0\nnames=')"
}

@test "a critical vulnerability fails the check and is named with the library and the versions" {
  report_with 113 "$tomcat"
  run bash "$CRITICAL_LIBRARIES" "$report"
  assert_failure
  assert_line "- CVE-2026-118028: org.apache.tomcat.embed:tomcat-embed-core 11.0.27, fixed in 11.0.29, 10.1.62"
  assert_equal "$(step_output)" "$(printf 'libraries=113\ncritical=1\nnames=CVE-2026-118028: org.apache.tomcat.embed:tomcat-embed-core 11.0.27, fixed in 11.0.29, 10.1.62')"
}

@test "two vulnerabilities are both named; one without a fixed version says so" {
  report_with 60 "$tomcat" '{"VulnerabilityID":"CVE-2","PkgName":"a:b","InstalledVersion":"1"}'
  run bash "$CRITICAL_LIBRARIES" "$report"
  assert_failure
  assert_line "- CVE-2: a:b 1, no fixed version yet"
  assert_equal "$(grep '^names=' "$GITHUB_OUTPUT")" "names=CVE-2026-118028: org.apache.tomcat.embed:tomcat-embed-core 11.0.27, fixed in 11.0.29, 10.1.62; CVE-2: a:b 1, no fixed version yet"
}

@test "too few libraries fail the check: 49 are too few, 50 are enough" {
  report_with 49
  run bash "$CRITICAL_LIBRARIES" "$report"
  assert_failure
  assert_line --partial "did not read the libraries"
  report_with 50
  run bash "$CRITICAL_LIBRARIES" "$report"
  assert_success
}

@test "two vulnerabilities of one library in two parts of the report are both counted and named" {
  report_with 60 "$tomcat"
  jq --argjson one "$tomcat" '.Results += [{Vulnerabilities: [$one | .VulnerabilityID = "CVE-2"]}]' "$report" > "$report.new"
  mv "$report.new" "$report"
  run bash "$CRITICAL_LIBRARIES" "$report"
  assert_failure
  assert_line "Libraries read by Trivy: 60. Critical vulnerabilities: 2."
  assert_line --partial "- CVE-2026-118028: "
  assert_line --partial "- CVE-2: "
  assert_regex "$(grep '^names=' "$GITHUB_OUTPUT")" "^names=CVE-2026-118028: .*; CVE-2: "
}

@test "the libraries of every part of the report are counted" {
  jq -n '{Results: [range(2) | {Packages: [range(30) | {Name: "library-\(.)"}]}]}' > "$report"
  run bash "$CRITICAL_LIBRARIES" "$report"
  assert_success
  assert_equal "$(step_output)" "$(printf 'libraries=60\ncritical=0\nnames=')"
}

@test "a missing report or a report that is not JSON fails the check" {
  run bash "$CRITICAL_LIBRARIES" "$report"
  assert_failure
  echo 'not json' > "$report"
  run bash "$CRITICAL_LIBRARIES" "$report"
  assert_failure
  assert_equal "$(step_output)" ""
}

@test "a command that fails without a word ends the check and is named: a vulnerability is not told without its name" {
  local command number
  report_with 113 "$tomcat"
  # jq counts the libraries, counts the vulnerabilities and names them.
  while read -r command number; do
    run_failing "$command" "$number" '*' "$CRITICAL_LIBRARIES" "$report"
    assert_named critical-libraries.sh
    assert_equal "$(step_output)" ""
  done << 'CALLS'
jq 1
jq 2
jq 3
sort 1
CALLS
}

@test "the text of the report breaks neither the log nor the table of the summary" {
  report_with 60 '{"VulnerabilityID":"CVE-3","PkgName":"a|b\n::error::c ##[error]d","InstalledVersion":"`1`<b>"}'
  run bash "$CRITICAL_LIBRARIES" "$report"
  assert_failure
  refute_line --regexp '^[[:space:]]*::'
  refute_output --partial '##['
  refute_output --regexp '[|`<>]'
  assert_equal "$(wc -l < "$GITHUB_OUTPUT")" 3
}
