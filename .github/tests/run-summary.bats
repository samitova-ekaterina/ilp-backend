#!/usr/bin/env bats
# The rows of the summary about the new issues, the critical vulnerabilities, the local environment and the broken copies, and the lost results of every job.

# Compiled once: each start from the source would compile it again, and the broken copies start it thousands of times.
setup_file() {
  load helpers
  javac -d "$BATS_FILE_TMPDIR" "$RUN_SUMMARY"
}

setup() {
  load helpers
  SUMMARY=(java -XX:TieredStopAtLevel=1 -cp "$BATS_FILE_TMPDIR" RunSummary)
  unset TESTS INTEGRATION_TESTS COVERAGE MUTATION TRIVY FAKE_COMMANDS FAKE_REGISTRY RUN_RULES BROKEN_COPIES FOUND WIREMOCK_JAR GITHUB_REF_TYPE
  unset READ README MARKDOWN_ONLY REASON BUILD_SECONDS START PUBLISH ADDRESS AGAIN ATTEMPT VERSION_NAME LOOKUP TAKE CHOOSE COMMIT DEPLOY REQUEST DEPLOY_ID LATE HEALTH TAG DEVELOP
  unset MIGRATIONS KEEP_MIGRATIONS
  unset BUILD CHECK WAITED LANGUAGES REMOVED WHY ANALYSIS NEW_ISSUES ISSUES CRITICAL VULNERABILITIES LIBRARIES LICENCES COPIES CAUGHT UNCHECKED PART
  cd "$BATS_TEST_TMPDIR" || return 1
}

row() { "${SUMMARY[@]}" "$1" 2> /dev/null | grep -F "| $2 |"; }

@test "the pipeline starts it from the source, without a build" {
  FORMAT=success run java "$RUN_SUMMARY" style
  assert_success
  assert_line "| Code format: Spotless | passed |"
}

@test "the changed files: which checks are needed, and how the comparison of README ended" {
  READ=success README=failure MARKDOWN_ONLY=false REASON="1 of 2 changed files are not .md files" run "${SUMMARY[@]}" changes
  assert_success
  assert_line "| Changed files | the checks of the code are needed: 1 of 2 changed files are not .md files |"
  assert_line "| What README says about Docker | failed |"
  READ=success README=success MARKDOWN_ONLY=true REASON="only .md files changed: 1" run "${SUMMARY[@]}" changes
  assert_success
  assert_line "| Changed files | only .md files changed: 1; the checks of the code are skipped |"
  assert_line "| What README says about Docker | passed |"
}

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

# local_rows: the results of the rows of the local environment: four, and after a failure a fifth with its reason.
local_rows() { "${SUMMARY[@]}" local-environment 2> /dev/null | tail -n +3 | sed 's/.* | \(.*\) |$/\1/'; }

@test "the local environment: a right answer, a failure with the reason that the script names, and no guess about an action without a result" {
  assert_equal "$(BUILD=success CHECK=success WAITED=27 LANGUAGES=2 REMOVED=true local_rows)" $'passed\nhealthy after 27 s\n2 languages\nremoved with its data'
  # The reason is the text of the script; an action without a result may have failed or not begun.
  assert_equal "$(BUILD=success CHECK=failure WAITED=27 REMOVED=true WHY='No log.' local_rows)" $'passed\nhealthy after 27 s\nno result\nremoved with its data\nNo log.'
  assert_equal "$(BUILD=success CHECK=failure REMOVED=true WHY='No start.' local_rows)" $'passed\nno result\nno result\nremoved with its data\nNo start.'
  assert_equal "$(BUILD=success CHECK=failure WAITED=27 LANGUAGES=2 REMOVED=false WHY='Not removed.' local_rows)" $'passed\nhealthy after 27 s\n2 languages\nnot confirmed: the log says why\nNot removed.'
  assert_equal "$(BUILD=success CHECK=failure WAITED=27 REMOVED=true local_rows)" $'passed\nhealthy after 27 s\nno result\nremoved with its data\nnot named: the log says what happened'
  assert_equal "$(BUILD=success CHECK=failure WHY='No program.' local_rows)" $'passed\nno result\nno result\nno result\nNo program.'
  assert_equal "$(BUILD=failure CHECK=skipped local_rows)" $'failed\nnot run\nnot run\nnot run'
  assert_equal "$(BUILD=success CHECK=cancelled local_rows)" $'passed\ncancelled\ncancelled\ncancelled'
  assert_equal "$(BUILD=success CHECK=cancelled WAITED=27 local_rows)" $'passed\nhealthy after 27 s\ncancelled\ncancelled'
}

@test "the local environment: a result that got lost is not called passed and fails the step" {
  local lost="the result is missing" removed
  assert_equal "$(BUILD=success CHECK=success local_rows)" "passed"$'\n'"$lost"$'\n'"$lost"$'\n'"$lost"
  assert_equal "$(BUILD=success CHECK=success LANGUAGES=2 REMOVED=true local_rows)" "passed"$'\n'"$lost"$'\n2 languages\nremoved with its data'
  assert_equal "$(BUILD=success CHECK=success WAITED=27 REMOVED=true local_rows)" $'passed\nhealthy after 27 s\n'"$lost"$'\nremoved with its data'
  assert_equal "$(BUILD=success CHECK=success WAITED=27 LANGUAGES=2 local_rows)" $'passed\nhealthy after 27 s\n2 languages\n'"$lost"
  # The script does not pass when the set is not removed, so such a word was not written by it.
  assert_equal "$(BUILD=success CHECK=success WAITED=27 LANGUAGES=2 REMOVED=false local_rows)" $'passed\nhealthy after 27 s\n2 languages\n'"$lost"
  for removed in '' false; do
    BUILD=success CHECK=success WAITED=27 LANGUAGES=2 REMOVED="$removed" run "${SUMMARY[@]}" local-environment
    assert_failure 1
  done
  BUILD=success CHECK=success WAITED=27 LANGUAGES=2 REMOVED=true run "${SUMMARY[@]}" local-environment
  assert_success
}

# lost <part> <row> <outputs of the step...>: with all of them the row is not called missing; without any one of them it is, and the step fails.
lost() {
  local part="$1" row="$2" without
  shift 2
  run env "$@" "${SUMMARY[@]}" "$part"
  assert_success
  refute_output --partial "the result is missing"
  for without in "$@"; do
    # The outcome of the step itself stays.
    if [[ "$without" = *=success ]]; then continue; fi
    run env "$@" "${without%%=*}=" "${SUMMARY[@]}" "$part"
    assert_failure 1
    assert_line "| $row | the result is missing |"
  done
}

@test "a result that got lost on its way to the summary is not called passed and fails the step, in every job" {
  lost changes "Changed files" READ=success MARKDOWN_ONLY=false REASON="no file changed"
  lost tests "New issues in the pull request: SonarQube Cloud" NEW_ISSUES=success ISSUES=0
  lost image "Image build" BUILD=success BUILD_SECONDS=20
  lost publish "Image in the registry" PUBLISH=success FOUND=false ADDRESS=image@sha256:1
  lost publish "Image in the registry" PUBLISH=success FOUND=true AGAIN=true ADDRESS=image@sha256:1
  export GITHUB_REF_TYPE=tag GITHUB_REF_NAME=v0.1.0
  lost publish "Image in the registry" PUBLISH=success FOUND=true AGAIN=true ADDRESS=image@sha256:1
  lost pipeline-steps "Broken copies of the steps caught by the tests" BROKEN_COPIES=success COPIES=69 CAUGHT=69 UNCHECKED=0 PART="1 of 3"
  lost deploy "Image to deploy" CHOOSE=success COMMIT=1 ADDRESS=image@sha256:1
  lost deploy "Tag develop" TAG=success DEVELOP=kept
}

@test "the number of the libraries and the one of the vulnerabilities are missing each on its own" {
  run env TRIVY=success LIBRARIES=80 CRITICAL=0 "${SUMMARY[@]}" libraries
  assert_success
  run env TRIVY=success LIBRARIES= CRITICAL=0 "${SUMMARY[@]}" libraries
  assert_failure 1
  assert_line "| Libraries read by Trivy | the result is missing |"
  assert_line "| Critical vulnerabilities | 0 |"
  run env TRIVY=success LIBRARIES=80 CRITICAL= VULNERABILITIES="CVE-1: a:b 1" "${SUMMARY[@]}" libraries
  assert_failure 1
  assert_line "| Libraries read by Trivy | 80 |"
  assert_line "| Critical vulnerabilities | the result is missing |"
}

@test "a deployment whose results got lost is not called passed: each row names its own" {
  local all=(DEPLOY=success REQUEST=requested WAITED=60 HEALTH=UP)
  run env "${all[@]}" "${SUMMARY[@]}" deploy
  assert_success
  assert_line "| Deployment on Render | requested |"
  assert_line "| New version answers | after 60 s |"
  assert_line '| Overall health of the server | `UP` |'
  run env "${all[@]}" REQUEST= "${SUMMARY[@]}" deploy
  assert_failure 1
  assert_line "| Deployment on Render | the result is missing |"
  run env "${all[@]}" WAITED= "${SUMMARY[@]}" deploy
  assert_failure 1
  assert_line "| New version answers | the result is missing |"
  run env "${all[@]}" HEALTH= "${SUMMARY[@]}" deploy
  assert_failure 1
  assert_line "| Overall health of the server | the result is missing |"
}

# report <folder> <file> <text>: the report that the row reads.
report() { mkdir -p "$1"; echo "$3" > "$1/$2"; }

# needs_report <part> <row> <variable of the step> <folder> <file> <report without results> <report with one> <words of the row>
needs_report() {
  local part="$1" row="$2" step="$3" folder="$4" file="$5" empty="$6" full="$7" words="$8" state
  report "$folder" "$file" "$full"
  run env "$step=success" "${SUMMARY[@]}" "$part"
  assert_success
  assert_line "| $row | $words |"
  report "$folder" "$file" "$empty"
  run env "$step=success" "${SUMMARY[@]}" "$part"
  assert_failure 1
  assert_line "| $row | the result is missing |"
  rm "$folder/$file"
  run env "$step=success" "${SUMMARY[@]}" "$part"
  assert_failure 1
  assert_line "| $row | the result is missing |"
  for state in failure cancelled skipped; do
    run env "$step=$state" "${SUMMARY[@]}" "$part"
    assert_success
    assert_line "| $row | no report |"
  done
}

@test "a step that has passed without a report, or with a report without results, is not called passed" {
  local none='<testsuites/>' one='<testsuite name="a" tests="9" failures="0" errors="0" skipped="0"/>' nine="9 passed, 0 failed, 0 skipped"
  export WIREMOCK_JAR=wiremock.jar
  needs_report tests "Fast tests" TESTS build/test-results/test TEST-a.xml "$none" "$one" "$nine"
  needs_report tests "Tests with a real PostgreSQL" INTEGRATION_TESTS build/test-results/integrationTest TEST-a.xml "$none" "$one" "$nine"
  needs_report tests "Coverage of lines" COVERAGE build/reports/jacoco/test jacocoTestReport.xml '<report/>' '<report><counter type="LINE" missed="1" covered="4"/></report>' "80.0 %"
  needs_report mutation "Mutants detected by the tests" MUTATION build/reports/pitest mutations.xml '<mutations/>' '<mutations><mutation detected="true"/></mutations>' "1 of 1"
  needs_report pipeline-steps "Tests of the steps with fake docker, git and curl commands" FAKE_COMMANDS build/pipeline-tests/fake-commands report.xml "$none" "$one" "$nine"
  needs_report pipeline-steps "Tests with the real docker buildx and a fake registry" FAKE_REGISTRY build/pipeline-tests/fake-registry report.xml "$none" "$one" "$nine"
  needs_report pipeline-steps "Tests of the jobs to run, of All checks, of the vulnerabilities, of the summary, of the parts and of the Compose file" RUN_RULES build/pipeline-tests/run-rules report.xml "$none" "$one" "$nine"
}

# damaged <part> <row> <variable of the step> <text of a damaged report>...: next to a whole report each of them is noticed, the table
# stays whole, and a step that has not passed keeps its own end.
damaged() {
  local part="$1" row="$2" step="$3" text rows
  shift 3
  rows=$("${SUMMARY[@]}" "$part" 2> /dev/null | wc -l)
  for text in "$@"; do
    printf '%s' "$text" > "$DAMAGED_FILE"
    run env "$step=success" "${SUMMARY[@]}" "$part"
    assert_failure 1
    assert_line "| $row | the result is missing |"
    assert_equal "$(grep -c '^|' <<< "$output")" "$rows"
    run env "$step=failure" "${SUMMARY[@]}" "$part"
    assert_success
    assert_line "| $row | the report is damaged |"
  done
}

@test "one damaged report among whole ones is noticed: cut, empty, without a number or with impossible ones" {
  local name kind whole bad right=' tests="9" failures="0" errors="0" skipped="0"/>'
  # The whole report of Gradle stands before the damaged one and after it; bats has one report with several groups.
  for name in a z bats; do
    rm -rf build
    kind="<testsuite name=\"$name\""
    whole="$kind$right"
    bad=('' '<testsuites/>' "<testsuites>$kind tests=\"1\" failures=\"0\" errors=\"0\" skipped=\"0\"/>" "$kind failures=\"0\" errors=\"0\" skipped=\"0\"/>"
      "$kind tests=\"1\" errors=\"0\" skipped=\"0\"/>" "$kind tests=\"1\" failures=\"0\" skipped=\"0\"/>" "$kind tests=\"1\" failures=\"0\" errors=\"0\"/>"
      "$kind tests=\"1\" failures=\"2\" errors=\"0\" skipped=\"0\"/>" "$kind tests=\"1\" failures=\"2147483647\" errors=\"1\" skipped=\"0\"/>"
      "$kind tests=\"1\" failures=\"0\" errors=\"0\" skipped=\"-1\"/>" "$kind tests=\"many\" failures=\"0\" errors=\"0\" skipped=\"0\"/>"
      "<testsuites>$whole$kind tests=\"0\" failures=\"0\" errors=\"0\" skipped=\"0\"/></testsuites>")
    if [[ "$name" = bats ]]; then
      mkdir -p build/pipeline-tests/fake-commands
      DAMAGED_FILE=build/pipeline-tests/fake-commands/report.xml
      damaged pipeline-steps "Tests of the steps with fake docker, git and curl commands" FAKE_COMMANDS "${bad[@]}"
    else
      report build/test-results/test TEST-m.xml "<testsuite name=\"m\"$right"
      DAMAGED_FILE="build/test-results/test/TEST-$name.xml"
      # The last two are the report of another class and one that does not name its class.
      damaged tests "Fast tests" TESTS "${bad[@]}" "<testsuite name=\"m\"$right" "<testsuite$right"
    fi
  done
  mkdir -p build/reports/jacoco/test build/reports/pitest
  DAMAGED_FILE=build/reports/jacoco/test/jacocoTestReport.xml
  damaged tests "Coverage of lines" COVERAGE '' '<report><counter type="LINE" missed="1" covered="4"/>' '<report><counter type="LINE" covered="4"/></report>' '<report><counter type="LINE" missed="1"/></report>' \
    '<report><counter type="LINE" missed="1" covered="4"/><counter type="LINE" missed="0" covered="10"/></report>' \
    '<report><counter type="LINE" missed="0" covered="10"/><counter type="LINE" missed="1" covered="4"/></report>'
  DAMAGED_FILE=build/reports/pitest/mutations.xml
  damaged mutation "Mutants detected by the tests" MUTATION '' '<mutations><mutation detected="true"/>' '<mutations><mutation detected="true"/><mutation/></mutations>' '<mutations><mutation detected="broken"/></mutations>'
}

@test "a report that cannot be opened is a damaged one, and the other rows stay" {
  local one='<testsuite name="a" tests="9" failures="0" errors="0" skipped="0"/>' folder state words
  # A link to a file that is gone: it is in the list of the folder, and opening it fails.
  report build/test-results/test TEST-a.xml "$one"
  report build/test-results/integrationTest TEST-a.xml "$one"
  mkdir -p build/reports/jacoco/test build/reports/pitest
  ln -s "$PWD/none" build/test-results/test/TEST-b.xml
  ln -s "$PWD/none" build/reports/jacoco/test/jacocoTestReport.xml
  ln -s "$PWD/none" build/reports/pitest/mutations.xml
  for state in success failure; do
    words=$([[ "$state" = success ]] && echo "the result is missing" || echo "the report is damaged")
    run env TESTS=$state COVERAGE=$state INTEGRATION_TESTS=success "${SUMMARY[@]}" tests
    if [[ "$state" = success ]]; then assert_failure 1; else assert_success; fi
    assert_line "| Fast tests | $words |"
    assert_line "| Coverage of lines | $words |"
    assert_line "| Tests with a real PostgreSQL | 9 passed, 0 failed, 0 skipped |"
    run env MUTATION=$state "${SUMMARY[@]}" mutation
    assert_line "| Mutants detected by the tests | $words |"
  done
  # The folder itself cannot be read either.
  mv build/test-results/integrationTest build/tests && ln -s "$PWD/none" build/test-results/integrationTest
  run env INTEGRATION_TESTS=success TESTS=failure COVERAGE=failure "${SUMMARY[@]}" tests
  assert_failure 1
  assert_line "| Tests with a real PostgreSQL | the result is missing |"
  assert_line "| Fast tests | the report is damaged |"
  export WIREMOCK_JAR=wiremock.jar
  mkdir -p build/pipeline-tests
  report build/pipeline-tests/run-rules report.xml "$one"
  for folder in fake-commands fake-registry; do ln -s "$PWD/none" "build/pipeline-tests/$folder"; done
  run env FAKE_COMMANDS=success FAKE_REGISTRY=failure RUN_RULES=success "${SUMMARY[@]}" pipeline-steps
  assert_failure 1
  assert_line "| Tests of the steps with fake docker, git and curl commands | the result is missing |"
  assert_line "| Tests with the real docker buildx and a fake registry | the report is damaged |"
  assert_line --partial "of the parts and of the Compose file | 9 passed, 0 failed, 0 skipped |"
}

@test "only the reports of the step itself are read: a copy in a folder inside and a strange file next to them change nothing" {
  local one='<testsuite name="a" tests="9" failures="0" errors="0" skipped="0"/>' strange name
  report build/test-results/test TEST-a.xml "$one"
  report build/test-results/test 'TEST-b$Inner.xml' '<testsuite name="b$Inner" tests="1" failures="0" errors="0" skipped="0"/>'
  report build/reports/jacoco/test jacocoTestReport.xml '<report><counter type="LINE" missed="1" covered="4"/></report>'
  report build/pipeline-tests/run-rules report.xml "$one"
  for strange in "$one" '<testsuite' '<report><counter type="LINE" missed="0" covered="1"/></report>'; do
    report build/test-results/test/old TEST-a.xml "$strange"
    report build/pipeline-tests/run-rules/old report.xml "$strange"
    for name in a.xml z.xml TEST-a.xml.bak; do
      report build/test-results/test "$name" "$strange"
      report build/pipeline-tests/run-rules "$name" "$strange"
      report build/reports/jacoco "$name" "$strange"
      report build/reports/jacoco/test "$name" "$strange"
    done
    run env TESTS=success COVERAGE=success "${SUMMARY[@]}" tests
    assert_success
    assert_line "| Fast tests | 10 passed, 0 failed, 0 skipped |"
    assert_line "| Coverage of lines | 80.0 % |"
    run env RUN_RULES=success "${SUMMARY[@]}" pipeline-steps
    assert_success
    assert_line --partial "of the parts and of the Compose file | 9 passed, 0 failed, 0 skipped |"
  done
  # The name must be the whole name of the class.
  report build/test-results/test TEST-a-copy.xml "$one"
  run env TESTS=success COVERAGE=success "${SUMMARY[@]}" tests
  assert_failure 1
  assert_line "| Fast tests | the result is missing |"
  # A group that did not run has no folder: it has no report, and not a damaged one.
  run "${SUMMARY[@]}" pipeline-steps
  assert_line "| Tests of the steps with fake docker, git and curl commands | no report |"
  # They do not stand in for a report that is lost either.
  rm build/test-results/test/TEST-*.xml build/pipeline-tests/run-rules/report.xml
  run env TESTS=success COVERAGE=success "${SUMMARY[@]}" tests
  assert_failure 1
  assert_line "| Fast tests | the result is missing |"
  run env RUN_RULES=success "${SUMMARY[@]}" pipeline-steps
  assert_failure 1
  assert_line --partial "of the parts and of the Compose file | the result is missing |"
}

@test "numbers that are too large together keep their sum" {
  report build/test-results/test TEST-a.xml '<testsuite name="a" tests="2147483647" failures="0" errors="0" skipped="0"/>'
  report build/test-results/test TEST-b.xml '<testsuite name="b" tests="2" failures="0" errors="0" skipped="0"/>'
  report build/reports/jacoco/test jacocoTestReport.xml '<report><counter type="LINE" missed="2147483647" covered="2147483647"/></report>'
  run env TESTS=success COVERAGE=success "${SUMMARY[@]}" tests
  assert_success
  assert_line "| Fast tests | 2147483649 passed, 0 failed, 0 skipped |"
  assert_line "| Coverage of lines | 50.0 % |"
}

@test "failed tests in the report of a step that has passed are a contradiction, in the one of a failed step they are its result" {
  report build/test-results/test TEST-a.xml '<testsuite name="a" tests="9" failures="1" errors="1" skipped="3"/>'
  run env TESTS=success "${SUMMARY[@]}" tests
  assert_failure 1
  assert_line "| Fast tests | the result is missing |"
  run env TESTS=failure "${SUMMARY[@]}" tests
  assert_success
  assert_line "| Fast tests | 4 passed, 2 failed, 3 skipped |"
}

@test "a deployment: the image is that of this commit or of another one, and nobody has compared which of the two is newer" {
  export GITHUB_SHA=2222222 ADDRESS=ghcr.io/a@sha256:b CHOOSE=success
  run env COMMIT=2222222 "${SUMMARY[@]}" deploy
  assert_line '| Image to deploy | `ghcr.io/a@sha256:b`, the image of this commit `2222222` |'
  run env COMMIT=1111111 "${SUMMARY[@]}" deploy
  assert_line '| Image to deploy | `ghcr.io/a@sha256:b`, the image of another commit of develop `1111111` |'
}

# return_rows: the results of the first two rows of a return.
return_rows() { "${SUMMARY[@]}" return 2> /dev/null | sed -n 's/.* | \(.*\) |$/\1/p' | sed -n '3,4p'; }

@test "a return: how many files of the migrations the version may not know, whether the owner has agreed to them, and which image it is" {
  local image='`ghcr.io/a@sha256:b`'
  export GITHUB_SHA=2222222 COMMIT=1111111 ADDRESS=ghcr.io/a@sha256:b
  assert_equal "$(CHOOSE=success MIGRATIONS=0 KEEP_MIGRATIONS=false return_rows)" "none"$'\n'"$image, the image of an earlier commit of develop \`1111111\`"
  assert_equal "$(CHOOSE=success MIGRATIONS=3 KEEP_MIGRATIONS=true return_rows | head -n 1)" "3, agreed to in the form; the log names them"
  assert_equal "$(CHOOSE=success MIGRATIONS=0 COMMIT=2222222 return_rows | tail -n 1)" "$image, the image of this commit \`2222222\`"
  assert_equal "$(CHOOSE=failure MIGRATIONS=3 KEEP_MIGRATIONS=false return_rows)" $'3, not agreed to in the form; the log names them\nnot chosen: the log says why'
  assert_equal "$(CHOOSE=failure MIGRATIONS='' return_rows)" $'not counted\nnot chosen: the log says why'
  # The script passes only with a whole number, and with changed files only with the agreement.
  local results
  for results in 'MIGRATIONS= KEEP_MIGRATIONS=true' 'MIGRATIONS=x KEEP_MIGRATIONS=true' 'MIGRATIONS=-1 KEEP_MIGRATIONS=true' \
    'MIGRATIONS=7 KEEP_MIGRATIONS=' 'MIGRATIONS=7 KEEP_MIGRATIONS=false' MIGRATIONS=7; do
    # shellcheck disable=SC2086 # the words are the results
    run env CHOOSE=success $results "${SUMMARY[@]}" return
    assert_failure 1
    assert_line "| Files of the migrations that this version may not know | the result is missing |"
  done
  # The other rows are those of every deployment.
  run env CHOOSE=success MIGRATIONS=0 DEPLOY=success REQUEST=requested DEPLOY_ID=dep-1 WAITED=70 HEALTH=UP TAG=success DEVELOP=moved "${SUMMARY[@]}" return
  assert_success
  assert_line "| New version answers | after 70 s |"
  assert_line "| Tag develop | moved to the deployed image |"
}

@test "a deployment that did not end: not confirmed by Render, stopped while it waited, too late" {
  run env DEPLOY=failure REQUEST=unconfirmed "${SUMMARY[@]}" deploy
  assert_success
  assert_line "| Deployment on Render | not confirmed: Render did not confirm the request; whether a deployment started is not known |"
  assert_line "| New version answers | not checked |"
  run env DEPLOY=cancelled REQUEST=requested "${SUMMARY[@]}" deploy
  assert_success
  assert_line "| New version answers | cancelled: the step was stopped while it waited |"
  run env DEPLOY=cancelled REQUEST=already "${SUMMARY[@]}" deploy
  assert_line "| New version answers | cancelled: the step was stopped while it waited |"
  run env DEPLOY=cancelled REQUEST= "${SUMMARY[@]}" deploy
  assert_line "| Deployment on Render | cancelled |"
  assert_line "| New version answers | not checked |"
  # Only the script knows whether the time was over: the same failure can come from a command that failed at once.
  local request
  for request in requested already; do
    run env DEPLOY=failure REQUEST=$request LATE=true "${SUMMARY[@]}" deploy
    assert_success
    assert_line --partial "| New version answers | not within 20 minutes;"
    run env DEPLOY=failure REQUEST=$request LATE= "${SUMMARY[@]}" deploy
    assert_success
    assert_line "| New version answers | not found out: a command of the step failed, the log says which |"
  done
}

@test "a deployment that was stopped or failed after the new version had answered says when it answered" {
  local state request
  for state in cancelled failure; do
    for request in requested already; do
      run env DEPLOY=$state REQUEST=$request WAITED=0 HEALTH= "${SUMMARY[@]}" deploy
      assert_success
      assert_line "| New version answers | after 0 s |"
      assert_line "| Overall health of the server | not checked |"
      run env DEPLOY=$state REQUEST=$request WAITED=30 HEALTH=DOWN "${SUMMARY[@]}" deploy
      assert_line "| New version answers | after 30 s |"
      assert_line '| Overall health of the server | `DOWN` |'
      assert_line --partial "| not moved: the step of the deployment ended badly after the new version had answered |"
      run env DEPLOY=$state REQUEST=$request WAITED=30 HEALTH=unknown "${SUMMARY[@]}" deploy
      assert_line "| Overall health of the server | not read |"
    done
  done
}

@test "the lost answer of the lookup is named also when nothing was published" {
  local row="Image in the registry" state
  for state in failure cancelled skipped; do
    run env LOOKUP=success FOUND= TAKE=skipped PUBLISH=$state "${SUMMARY[@]}" publish
    assert_failure 1
    assert_line "| $row | the result is missing: the lookup did not say whether the image is in the registry |"
  done
  run env LOOKUP=success FOUND= PUBLISH=failure ATTEMPT=1 "${SUMMARY[@]}" publish
  assert_failure 1
  assert_line --partial "| $row | not confirmed: the step stopped after it began to push the image of the commit"
  assert_line --partial "; of the lookup the result is missing |"
  run env LOOKUP=success FOUND=false PUBLISH=failure "${SUMMARY[@]}" publish
  assert_success
  assert_line "| $row | failed |"
  run env LOOKUP=failure FOUND= PUBLISH=skipped "${SUMMARY[@]}" publish
  assert_success
  assert_line "| $row | not published: the registry did not say whether the image of this commit exists |"
}

@test "tests with a fake registry that have passed left a report, whatever is known about WireMock" {
  run env FAKE_REGISTRY=success WIREMOCK_JAR= "${SUMMARY[@]}" pipeline-steps
  assert_failure 1
  assert_line "| Tests with the real docker buildx and a fake registry | the result is missing |"
  run env FAKE_REGISTRY=skipped WIREMOCK_JAR= "${SUMMARY[@]}" pipeline-steps
  assert_success
  assert_line "| Tests with the real docker buildx and a fake registry | not run: WireMock was not downloaded |"
}

@test "a job that stopped or did not run has no missing results" {
  local part state
  for state in failure cancelled skipped; do
    for part in changes tests libraries image publish deploy pipeline-steps; do
      run env READ=$state TRIVY=$state BROKEN_COPIES=$state NEW_ISSUES=$state BUILD=$state PUBLISH=$state CHOOSE=$state DEPLOY=$state TAG=$state "${SUMMARY[@]}" "$part"
      assert_success
      refute_output --partial "the result is missing"
    done
  done
}

@test "the broken copies: of one part, without parts, not checked, no report" {
  name="Broken copies of the steps caught by the tests"
  assert_equal "$(COPIES=48 CAUGHT=48 UNCHECKED=0 PART='2 of 3' row pipeline-steps "$name")" "| $name | 48 of 48 in the part 2 of 3 |"
  assert_equal "$(COPIES=144 CAUGHT=144 UNCHECKED=0 row pipeline-steps "$name")" "| $name | 144 of 144 |"
  assert_equal "$(COPIES=48 CAUGHT=46 UNCHECKED=1 PART='2 of 3' row pipeline-steps "$name")" "| $name | 46 of 48 in the part 2 of 3; not checked: 1, the log says why |"
  assert_equal "$(PART='' row pipeline-steps "$name")" "| $name | no report |"
}
