#!/usr/bin/env bats
# The steps of the workflow that call the scripts for the new issues, the images and the vulnerabilities: their conditions, their
# values and their order. The text of a step is compared whole, so a step that is switched off or gets another value fails a test.

setup() {
  load helpers
  prepare_step
  use_fake_docker
}

teardown() { check_fake_commands; }

# job_text <job>: the lines of the job without the comments.
job_text() { awk -v job="$1:" '/^  [^ #]/ { here = ($1 == job) } here && !/^ *#/' "$WORKFLOW"; }

# step_text <job> <name of the step>: the lines of the step without the comments.
step_text() { job_text "$1" | awk -v name="      - name: $2" '/^      - / { here = ($0 == name) } here && NF'; }

# job_head <job>: the lines of the job before its steps.
job_head() { job_text "$1" | sed '/^    steps:$/,$d'; }

# assert_order <job> <text>...: every text stands in the job once, one after another.
assert_order() {
  local job="$1" before=0 text lines
  shift
  for text in "$@"; do
    lines=$(job_text "$job" | grep -n -F -e "$text" | cut -d : -f 1)
    if [[ ! "$lines" =~ ^[0-9]+$ || "$lines" -le "$before" ]]; then
      fail "In the job $job '$text' stands on the lines '$lines', but one line after the line $before is expected."
    fi
    before="$lines"
  done
}

@test "the runs of one pull request analyse and read the new issues in turn" {
  assert_equal "$(job_head tests)" "$(cat << 'TEXT'
  tests:
    name: Tests and coverage
    needs: build
    concurrency:
      group: tests-${{ github.event.pull_request.number || github.run_id }}
      cancel-in-progress: false
      queue: max
    runs-on: ubuntu-latest
    timeout-minutes: 30
TEXT
  )"
}

@test "nothing lets the jobs of the libraries and of the image be skipped or fail unseen" {
  assert_equal "$(job_head libraries)" "$(cat << 'TEXT'
  libraries:
    name: 'Libraries: licences and vulnerabilities'
    needs: build
    runs-on: ubuntu-latest
TEXT
  )"
  assert_equal "$(job_head image)" "$(cat << 'TEXT'
  image:
    name: Container image
    needs: build
    runs-on: ubuntu-latest
    env:
      IMAGE: ghcr.io/${{ github.repository }}
TEXT
  )"
}

@test "All checks waits for every job before it, runs always and lets its script decide" {
  local jobs
  jobs=$(sed -n '/^jobs:$/,/^  all-checks:$/s/^  \([^ #:]*\):$/\1/p' "$WORKFLOW" | grep -v -x all-checks | paste -s -d , | sed 's/,/, /g')
  assert_equal "$(job_text all-checks | grep .)" "$(cat << TEXT
  all-checks:
    name: All checks
    if: always()
    needs: [$jobs]
    runs-on: ubuntu-latest
    steps:
      - name: Check out the code
        uses: actions/checkout@v6
      - name: Fail when the results of the other jobs break the rule
        env:
          RESULTS: \${{ toJSON(needs) }}
        run: bash .github/scripts/all-checks.sh
TEXT
  )"
}

@test "nothing is published or deployed before All checks" {
  assert_equal "$(job_head publish | grep -E '^    (needs|if):')" "$(cat << 'TEXT'
    needs: [changes, all-checks]
    if: ${{ github.event_name == 'push' && (github.ref == 'refs/heads/develop' || startsWith(github.ref, 'refs/tags/v')) && needs.changes.outputs.markdown-only != 'true' }}
TEXT
  )"
  assert_equal "$(job_head deploy | grep -E '^    (needs|if):')" "$(cat << 'TEXT'
    needs: publish
    if: ${{ github.event_name == 'push' && github.ref == 'refs/heads/develop' }}
TEXT
  )"
}

@test "no condition or shell of a step changes unseen: a step could be skipped or pass after a failure" {
  assert_equal "$(grep -E '^ *(- )?(if|shell|defaults|continue-on-error):' "$WORKFLOW" | sed 's/^ *//' | LC_ALL=C sort | uniq -c | sed 's/^ *//')" "$(cat << 'TEXT'
1 if: ${{ !cancelled() && env.WIREMOCK_JAR != '' }}
1 if: ${{ !cancelled() && env.WIREMOCK_VERSION != '' }}
1 if: ${{ !cancelled() && github.event_name == 'pull_request' && (steps.analysis.outcome == 'success' || steps.analysis.outcome == 'failure') }}
1 if: ${{ !cancelled() }}
1 if: ${{ (github.event_name == 'pull_request' && github.base_ref == 'develop' && github.event.pull_request.head.repo.full_name == github.repository) || (github.event_name != 'pull_request' && github.ref_name == 'develop') }}
1 if: ${{ github.event_name == 'push' && (github.ref == 'refs/heads/develop' || startsWith(github.ref, 'refs/tags/v')) && needs.changes.outputs.markdown-only != 'true' }}
3 if: ${{ github.event_name == 'push' && github.ref == 'refs/heads/develop' }}
1 if: ${{ github.ref_type == 'branch' && steps.lookup.outputs.found == 'false' }}
1 if: ${{ github.ref_type == 'tag' }}
2 if: ${{ needs.changes.outputs.markdown-only != 'true' }}
13 if: always()
9 shell: bash
TEXT
  )"
}

@test "no command that can go on after a failure appears unseen" {
  # Every line with an operator of the shell, without the conditions; each pipe to tee needs its shell: bash above.
  assert_equal "$(grep -v -E '^ *(#|if:|group:|FROM_FORK:|[a-z]+: \|$|if .*; then$)' "$WORKFLOW" | grep -E '[|&;]|set \+e|^ *(run: )?(true|:|exit 0) *$' |
    sed 's/^ *//' | LC_ALL=C sort | uniq -c | sed 's/^ *//')" "$(cat << 'TEXT'
1 code=$(timeout 120 docker wait start-check) || code=timeout
1 docker logs start-check > "$RUNNER_TEMP/start.log" 2>&1
4 echo "$TOKEN" | docker login ghcr.io --username "$GITHUB_ACTOR" --password-stdin
1 echo "$sum  $jar" | sha256sum --check --strict
1 echo "The image started the application; without settings it stopped, as expected."
1 echo "The tag $GITHUB_REF_NAME is not a version like v0.1.0; nothing is published."
1 if [ -z "$version" ]; then echo "The version of WireMock is not found in build.gradle."; exit 1; fi
1 run: java .github/scripts/RunSummary.java changes | tee -a "$GITHUB_STEP_SUMMARY"
1 run: java .github/scripts/RunSummary.java deploy | tee -a "$GITHUB_STEP_SUMMARY"
1 run: java .github/scripts/RunSummary.java image | tee -a "$GITHUB_STEP_SUMMARY"
1 run: java .github/scripts/RunSummary.java libraries | tee -a "$GITHUB_STEP_SUMMARY"
1 run: java .github/scripts/RunSummary.java mutation | tee -a "$GITHUB_STEP_SUMMARY"
1 run: java .github/scripts/RunSummary.java pipeline-steps | tee -a "$GITHUB_STEP_SUMMARY"
1 run: java .github/scripts/RunSummary.java publish | tee -a "$GITHUB_STEP_SUMMARY"
1 run: java .github/scripts/RunSummary.java style | tee -a "$GITHUB_STEP_SUMMARY"
1 run: java .github/scripts/RunSummary.java tests | tee -a "$GITHUB_STEP_SUMMARY"
1 run: sed -n 's/.*"\(postgres:[^"]*\)".*/\1/p' src/test/java/io/github/samitovaekaterina/ilp/TestDatabase.java | xargs bash .github/scripts/pull-images.sh
1 run: sed -nE 's/^[[:space:]]*FROM[[:space:]]+([^[:space:]]+).*/\1/Ip' Dockerfile | sort -u | xargs bash .github/scripts/pull-images.sh
1 sum=$(curl --proto '=https' --proto-redir '=https' --fail --silent --show-error --location --retry 4 --retry-all-errors --retry-delay 15 "$url.sha256" | grep -o -m 1 -E '^[0-9a-f]{64}')
4 trap 'docker logout ghcr.io > /dev/null || true' EXIT
TEXT
  )"
}

@test "the analysis waits for its verdict in a pull request and cannot be switched off unseen" {
  assert_equal "$(step_text tests 'Analyse the code with SonarQube Cloud')" "$(cat << 'TEXT'
      - name: Analyse the code with SonarQube Cloud
        id: analysis
        if: ${{ (github.event_name == 'pull_request' && github.base_ref == 'develop' && github.event.pull_request.head.repo.full_name == github.repository) || (github.event_name != 'pull_request' && github.ref_name == 'develop') }}
        env:
          SONAR_TOKEN: ${{ secrets.SONAR_TOKEN }}
        run: ./gradlew sonar -x test -Dsonar.qualitygate.wait=${{ github.event_name == 'pull_request' }}
TEXT
  )"
}

@test "the new issues are read after the analysis of a pull request, also after a negative verdict" {
  assert_equal "$(step_text tests 'Check that the pull request brings no new issues')" "$(cat << 'TEXT'
      - name: Check that the pull request brings no new issues
        id: new-issues
        if: ${{ !cancelled() && github.event_name == 'pull_request' && (steps.analysis.outcome == 'success' || steps.analysis.outcome == 'failure') }}
        env:
          PROJECT: samitova-ekaterina_ilp-backend
          PULL_REQUEST: ${{ github.event.pull_request.number }}
        run: bash .github/scripts/new-issues.sh
TEXT
  )"
  assert_order tests 'id: analysis' './gradlew sonar ' 'id: new-issues' 'RunSummary.java tests'
}

@test "the project of the new issues is the project of the analysis" {
  assert_equal "$(step_text tests 'Check that the pull request brings no new issues' | sed -n 's/^ *PROJECT: //p')" \
    "$(sed -n "s/.*sonar.projectKey'*, *'\([^']*\)'.*/\1/p" "$BATS_TEST_DIRNAME/../../build.gradle")"
}

@test "the critical vulnerabilities are read from the report of this run" {
  assert_equal "$(step_text libraries 'Check the libraries for known vulnerabilities')" "$(cat << 'TEXT'
      - name: Check the libraries for known vulnerabilities
        id: trivy
        run: |
          mkdir -p build/trivy
          docker run --rm -v "$PWD/build/libs:/scan:ro" -v "$PWD/build/trivy:/out" ghcr.io/aquasecurity/trivy:0.76.1 \
            rootfs --scanners vuln --severity CRITICAL --list-all-pkgs --format json --output /out/report.json --no-progress /scan
          bash .github/scripts/critical-libraries.sh build/trivy/report.json
TEXT
  )"
  assert_order libraries './gradlew bootJar' 'id: trivy' 'RunSummary.java libraries'
}

@test "the summary gets the results of the steps, also when they fail" {
  assert_equal "$(step_text tests 'Write the results to the summary of the run and to the log')" "$(cat << 'TEXT'
      - name: Write the results to the summary of the run and to the log
        if: always()
        shell: bash
        env:
          ANALYSIS: ${{ steps.analysis.outcome }}
          NEW_ISSUES: ${{ steps.new-issues.outcome }}
          ISSUES: ${{ steps.new-issues.outputs.issues }}
          FROM_FORK: ${{ github.event_name == 'pull_request' && github.event.pull_request.head.repo.full_name != github.repository }}
        run: java .github/scripts/RunSummary.java tests | tee -a "$GITHUB_STEP_SUMMARY"
TEXT
  )"
  assert_equal "$(step_text libraries 'Write the results to the summary of the run and to the log')" "$(cat << 'TEXT'
      - name: Write the results to the summary of the run and to the log
        if: always()
        shell: bash
        env:
          LICENCES: ${{ steps.licences.outcome }}
          LIBRARIES: ${{ steps.trivy.outputs.libraries }}
          CRITICAL: ${{ steps.trivy.outputs.critical }}
          VULNERABILITIES: ${{ steps.trivy.outputs.names }}
        run: java .github/scripts/RunSummary.java libraries | tee -a "$GITHUB_STEP_SUMMARY"
TEXT
  )"
}

# images_step <job>: the command that takes the images of the job.
images_step() {
  case "$1" in
    tests) step_text tests 'Take the image of PostgreSQL' ;;
    image) step_text image 'Take the images that the Dockerfile starts from' ;;
  esac | sed -n 's/^        run: //p'
}

@test "each job takes the images that it uses itself, before it uses them" {
  assert_equal "$(step_text tests 'Take the image of PostgreSQL')" "$(cat << 'TEXT'
      - name: Take the image of PostgreSQL
        run: sed -n 's/.*"\(postgres:[^"]*\)".*/\1/p' src/test/java/io/github/samitovaekaterina/ilp/TestDatabase.java | xargs bash .github/scripts/pull-images.sh
TEXT
  )"
  assert_equal "$(step_text image 'Take the images that the Dockerfile starts from')" "$(cat << 'TEXT'
      - name: Take the images that the Dockerfile starts from
        run: sed -nE 's/^[[:space:]]*FROM[[:space:]]+([^[:space:]]+).*/\1/Ip' Dockerfile | sort -u | xargs bash .github/scripts/pull-images.sh
TEXT
  )"
  assert_order tests 'name: Take the image of PostgreSQL' './gradlew integrationTest'
  assert_order image 'name: Take the images that the Dockerfile starts from' 'docker build '
  cd "$BATS_TEST_DIRNAME/../.." || return 1
  run bash -e -c "$(images_step tests)"
  assert_success
  assert_equal "$(cat "$FAKE_DOCKER/calls")" "pull --quiet $(grep -o -E 'postgres:[^"]+' src/test/java/io/github/samitovaekaterina/ilp/TestDatabase.java)"
  : > "$FAKE_DOCKER/calls"
  run bash -e -c "$(images_step image)"
  assert_success
  assert_equal "$(cat "$FAKE_DOCKER/calls")" "$(grep -o -E 'eclipse-temurin:[^ ]+' Dockerfile | sort -u | sed 's/^/pull --quiet /')"
}

@test "a job stops when both registries refuse its image, or when no image is found" {
  local job image
  cd "$BATS_TEST_DIRNAME/../.." || return 1
  for image in $(grep -h -o -E 'postgres:[^"]+|eclipse-temurin:[^ ]+' Dockerfile src/test/java/io/github/samitovaekaterina/ilp/TestDatabase.java | sort -u); do
    refuses "$image"
    refuses "public.ecr.aws/docker/library/$image"
  done
  for job in tests image; do
    run bash -e -c "$(images_step "$job")"
    assert_failure
    assert_output --partial "Neither Docker Hub nor"
  done
  cd "$BATS_TEST_TMPDIR" || return 1
  mkdir -p .github/scripts src/test/java/io/github/samitovaekaterina/ilp
  cp "$PULL_IMAGES" .github/scripts/pull-images.sh
  touch Dockerfile src/test/java/io/github/samitovaekaterina/ilp/TestDatabase.java
  for job in tests image; do
    run bash -e -c "$(images_step "$job")"
    assert_failure
    assert_output --partial "No image is named"
  done
}

@test "the step of the Dockerfile finds every form of FROM" {
  local command
  command=$(images_step image | sed 's/ bash .*/ echo/')
  cd "$BATS_TEST_TMPDIR" || return 1
  printf 'FROM a:1 AS x\nfrom b:2\n  FROM\tc:3\nCOPY --from=x /a /a\n# FROM d:4\n' > Dockerfile
  run bash -e -c "$command"
  assert_output "a:1 b:2 c:3"
}

@test "Ryuk is off in the step that runs the tests with a real PostgreSQL" {
  assert_equal "$(step_text tests 'Run the tests with a real PostgreSQL')" "$(cat << 'TEXT'
      - name: Run the tests with a real PostgreSQL
        env:
          SPRING_PROFILES_ACTIVE: json-logs
          TESTCONTAINERS_RYUK_DISABLED: 'true'
        run: ./gradlew integrationTest
TEXT
  )"
}

@test "the broken copies are not tried when a file of tests has not passed on the real scripts" {
  local file name reports="$BATS_TEST_TMPDIR/reports" left
  assert_equal "$(step_text pipeline-steps 'Check that the tests fail on broken copies of the steps')" "$(cat << 'TEXT'
      - name: Check that the tests fail on broken copies of the steps
        id: broken-copies
        run: bash .github/tests/broken-copies.sh
TEXT
  )"
  mkdir -p "$reports"
  # workflow.bats is left out of the reports, has a failure, no test at all or a skipped test, or there are no reports.
  for left in '' 'tests="9" failures="1" errors="0" skipped="0"' 'tests="0" failures="0" errors="0" skipped="0"' \
    'tests="9" failures="0" errors="0" skipped="1"' none; do
    for file in "$BATS_TEST_DIRNAME"/*.bats; do
      name=$(basename "$file")
      if [[ "$name" != workflow.bats ]]; then
        echo "<testsuite name=\"$name\" tests=\"9\" failures=\"0\" errors=\"0\" skipped=\"0\" time=\"1\">"
      elif [[ "$left" = tests* ]]; then
        echo "<testsuite name=\"$name\" $left time=\"1\">"
      else
        echo "<testsuite name=\"my-$name\" tests=\"9\" failures=\"0\" errors=\"0\" skipped=\"0\" time=\"1\">"
      fi
    done > "$reports/report.xml"
    # A good report of an earlier start beside a bad one does not help.
    if [[ "$left" = tests* ]]; then echo '<testsuite name="workflow.bats" tests="9" failures="0" errors="0" skipped="0" time="1">' > "$reports/old.xml"; fi
    name=workflow.bats
    if [[ "$left" = none ]]; then reports="$BATS_TEST_TMPDIR/nothing" name=all-checks.bats; fi
    run env REPORTS="$reports" timeout 20 bash "$BATS_TEST_DIRNAME/broken-copies.sh"
    assert_failure 1
    assert_output "The reports in build/pipeline-tests do not say that $name has passed on the real scripts, so the broken copies are not tried."
  done
}
