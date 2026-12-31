#!/usr/bin/env bats
# The whole workflow is compared with its outline; the steps that matter most are also checked one by one.

setup() {
  load helpers
  prepare_step
  use_fake_docker
  forget_compose_settings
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
  assert_equal "$(job_head local-environment)" "$(cat << 'TEXT'
  local-environment:
    name: Local environment
    needs: build
    runs-on: ubuntu-latest
    timeout-minutes: 15
TEXT
  )"
}

@test "the job that every run has reads the changed files, then compares README, and tells the outcome of each, also after a failure" {
  # Word for word: another commit in the checkout would compare another README, and an outcome of another step would call a failed check passed.
  assert_equal "$(job_text changes | sed '/^$/d; s/@v[0-9]*$//')" "$(cat << 'TEXT'
  changes:
    name: Changed files
    runs-on: ubuntu-latest
    outputs:
      markdown-only: ${{ steps.read.outputs.markdown-only }}
    steps:
      - name: Check out the code
        uses: actions/checkout
        with:
          fetch-depth: 0
      - name: Set up Java 25
        uses: actions/setup-java
        with:
          distribution: temurin
          java-version: '25'
      - name: Read the changed files
        id: read
        env:
          PUSH_BEFORE: ${{ github.event.before }}
          REQUEST_BASE: ${{ github.event.pull_request.base.sha }}
          REQUEST_HEAD: ${{ github.event.pull_request.head.sha }}
        run: bash .github/scripts/changed-files.sh
      - name: Compare what README says about Docker with the text that was checked
        id: readme
        run: bash .github/scripts/check-readme.sh
      - name: Write the results to the summary of the run and to the log
        if: always()
        shell: bash
        env:
          READ: ${{ steps.read.outcome }}
          README: ${{ steps.readme.outcome }}
          MARKDOWN_ONLY: ${{ steps.read.outputs.markdown-only }}
          REASON: ${{ steps.read.outputs.reason }}
        run: java .github/scripts/RunSummary.java changes | tee -a "$GITHUB_STEP_SUMMARY"
TEXT
  )"
}

@test "the local environment runs the image built from the application file of this run, and its failure is not hidden" {
  assert_order local-environment 'name: Take the application file of the job Build' 'docker build ' 'bash .github/scripts/local-environment.sh' 'RunSummary.java local-environment'
  assert_equal "$(step_text local-environment 'Build the image of the server' | sed -n 's/^        run: //p')" 'docker build --tag ilp-backend:local-check .'
  assert_equal "$(step_text local-environment 'Start the database and the server, ask for the languages and remove the set')" "$(cat << 'TEXT'
      - name: Start the database and the server, ask for the languages and remove the set
        id: check
        env:
          ILP_SERVER_IMAGE: ilp-backend:local-check
          ILP_SERVER_PORT: 9080
        run: bash .github/scripts/local-environment.sh
TEXT
  )"
}

@test "every value of a summary comes from a step of its job, and has the name of the step or of the output" {
  # The outline is written again after an intended change, so a wrong source could stay in it, and a failed check would be called passed.
  other_names() {
    local job name source origin step output
    for job in $(sed -n 's/^  \([a-z-]*\):$/\1/p' "$WORKFLOW"); do
      step_text "$job" 'Write the results to the summary of the run and to the log' | sed -n -E 's/^          ([A-Z0-9_]+): /\1 /p' | while read -r name source; do
        origin=$(sed -E 's/^\$\{\{ steps\.([a-z-]+)\.outcome \}\}$/\1/; s/^\$\{\{ steps\.[a-z-]+\.outputs\.([a-z-]+) \}\}$/\1/; s/-/_/g' <<< "$source")
        if [[ "${origin^^}" != "$name" ]]; then echo "$name: $source"; fi
        # GitHub gives an empty value for a step that the job does not have, and the summary would say "not run".
        step=$(sed -n -E 's/^\$\{\{ steps\.([a-z-]+)\..*$/\1/p' <<< "$source")
        if [[ -n "$step" ]] && ! job_text "$job" | grep -q -x -F "        id: $step"; then echo "$name: the job $job has no step $step"; fi
        # An output that the step does not write stays empty for ever.
        output=$(sed -n -E 's/^\$\{\{ steps\.[a-z-]+\.outputs\.([a-z-]+) \}\}$/\1/p' <<< "$source")
        if [[ -n "$output" ]] && ! work_of "$job" "$step" | grep -q -F -e "echo \"$output="; then echo "$name: the step $step of the job $job does not write $output"; fi
      done
    done
  }
  # work_of <job> <id of a step>: the lines of the step with the scripts that it starts; the shared write_tag writes its output for them.
  work_of() {
    local text script
    text=$(job_text "$1" | awk -v id="        id: $2" '/^      - / { if (found) exit; step = "" } { step = step $0 "\n" } $0 == id { found = 1 } END { if (found) printf "%s", step }')
    echo "$text"
    for script in $(grep -o '\.github/[a-z]*/[a-z-]*\.sh' <<< "$text"); do
      case "$script" in .github/scripts/*) script="$(dirname "$RUN_SUMMARY")/$(basename "$script")" ;; *) script="$BATS_TEST_DIRNAME/$(basename "$script")" ;; esac
      cat "$script"
      if grep -q 'write_tag ' "$script"; then cat "$(dirname "$RUN_SUMMARY")/registry.sh"; fi
    done
  }
  assert_equal "$(other_names)" "$(cat << 'TEXT'
FROM_FORK: ${{ github.event_name == 'pull_request' && github.event.pull_request.head.repo.full_name != github.repository }}
VULNERABILITIES: ${{ steps.trivy.outputs.names }}
BUILD_SECONDS: ${{ steps.build.outputs.seconds }}
REQUEST: ${{ steps.deploy.outputs.deploy }}
DEPLOY_ID: ${{ steps.deploy.outputs.id }}
TEXT
  )"
}

@test "the steps give the summaries every value that the program reads, and no other" {
  # A value that no step gives is empty for the program, and the row about it says less than is known. The names in quotes are the values;
  # LINE belongs to the report of the coverage, the rest is given by GitHub or by the step before.
  assert_equal "$(cat "$WORKFLOW" "$RETURN_WORKFLOW" | sed -n '/ name: Write the results to the summary/,/ run: java /s/^          \([A-Z0-9_]*\): .*/\1/p' | sort -u)" \
    "$(grep -o '"[A-Z][A-Z0-9_]*"' "$RUN_SUMMARY" | tr -d '"' | grep -v -x -e LINE -e WIREMOCK_JAR -e 'GITHUB_.*' | sort -u)"
  # A name of two summaries that one of them loses is still among those above.
  assert_equal "$(sed -n '/ name: Write the results to the summary/,/ run: java /s/^          \([A-Z0-9_]*\): .*/\1/p' "$WORKFLOW" | sort | uniq -d | paste -s -d ' ')" 'ADDRESS ATTEMPT BUILD WAITED'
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

@test "every job and every step has the conditions, the shell, the values, the commands and the order of the outline" {
  bash "$BATS_TEST_DIRNAME/workflow-outline.sh" "$WORKFLOW" > "$BATS_TEST_TMPDIR/outline.txt"
  run diff -u "$BATS_TEST_DIRNAME/workflow-outline.txt" "$BATS_TEST_TMPDIR/outline.txt"
  if [[ "$status" -ne 0 ]]; then
    fail "checks.yml differs from its outline. After an intended change write the outline again, in bash:
bash .github/tests/workflow-outline.sh > .github/tests/workflow-outline.txt
$output"
  fi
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
          TESTS: ${{ steps.tests.outcome }}
          INTEGRATION_TESTS: ${{ steps.integration-tests.outcome }}
          COVERAGE: ${{ steps.coverage.outcome }}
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
          TRIVY: ${{ steps.trivy.outcome }}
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
    # Its commands stand on the lines below "run: |".
    local-environment) step_text local-environment 'Take the images that the Dockerfile and the Compose file start from' ;;
  esac | sed -n -e 's/^        run: \([^|]\)/\1/p' -e 's/^          //p'
}

@test "the check of the built image fails when a class is missing from it, when it does not start, and when its log cannot be searched" {
  local commands log="$FAKE_DOCKER/start.log"
  commands=$(step_text image 'Check that the image starts the application' | sed '1,/^        run: |$/d; s/^          //')
  # A container that has stopped with an error, as it must without settings, and left this log.
  # shellcheck disable=SC2016 # the line of the fake command keeps its $ signs
  printf '%s\n' '#!/usr/bin/env bash' 'case "$1" in wait) echo 1 ;; logs) cat "$FAKE_DOCKER/start.log" ;; esac' > "$FAKE_DOCKER/bin/docker"
  echo 'Starting IlpApplication' > "$log"
  run bash -e -c "$commands"
  assert_success
  # The first search is for the start, the second one for a missing class.
  run_failing grep 1 '*' -e -c "$commands"
  assert_failure 1
  assert_line --partial "The image did not start the application"
  run_failing grep 2 '*' -e -c "$commands"
  assert_failure 1
  assert_line --partial "A class is missing from the image, or the log could not be searched"
  echo 'java.lang.NoClassDefFoundError: a/B' >> "$log"
  run bash -e -c "$commands"
  assert_failure 1
  assert_line --partial "A class is missing from the image, or the log could not be searched"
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
  assert_order local-environment 'name: Take the images that the Dockerfile and the Compose file start from' 'docker build '
  cd "$BATS_TEST_DIRNAME/../.." || return 1
  run bash -e -c "$(images_step tests)"
  assert_success
  assert_equal "$(cat "$FAKE_DOCKER/calls")" "pull --quiet $(grep -o -E 'postgres:[^"]+' src/test/java/io/github/samitovaekaterina/ilp/TestDatabase.java)"
  : > "$FAKE_DOCKER/calls"
  run bash -e -c "$(images_step image)"
  assert_success
  assert_equal "$(cat "$FAKE_DOCKER/calls")" "$(grep -o -E 'eclipse-temurin:[^ ]+' Dockerfile | sort -u | sed 's/^/pull --quiet /')"
  : > "$FAKE_DOCKER/calls"
  run bash -e -c "$(images_step local-environment)"
  assert_success
  assert_equal "$(cat "$FAKE_DOCKER/calls")" "$(printf 'pull --quiet %s\n' $(grep -o -E 'eclipse-temurin:[^ ]+' Dockerfile | sort -u) "$(grep -o -E 'postgres:[^"]+' src/test/java/io/github/samitovaekaterina/ilp/TestDatabase.java)")"
}

@test "a job stops when both registries refuse its image, or when no image is found" {
  local job image
  cd "$BATS_TEST_DIRNAME/../.." || return 1
  for image in $(grep -h -o -E 'postgres:[^"]+|eclipse-temurin:[^ ]+' Dockerfile src/test/java/io/github/samitovaekaterina/ilp/TestDatabase.java | sort -u); do
    refuses "$image"
    refuses "public.ecr.aws/docker/library/$image"
  done
  for job in tests image local-environment; do
    run bash -e -c "$(images_step "$job")"
    assert_failure
    assert_output --partial "Neither Docker Hub nor"
  done
  cd "$BATS_TEST_TMPDIR" || return 1
  mkdir -p .github/scripts src/test/java/io/github/samitovaekaterina/ilp
  cp "$PULL_IMAGES" .github/scripts/pull-images.sh
  touch Dockerfile docker-compose.yml src/test/java/io/github/samitovaekaterina/ilp/TestDatabase.java
  for job in tests image local-environment; do
    run bash -e -c "$(images_step "$job")"
    assert_failure
    assert_output --partial "No image is named"
  done
  # A Compose file in which no image is found is not hidden by a Dockerfile in which one is.
  echo 'FROM a:1' > Dockerfile
  printf 'services:\n  server:\n    image: a:1\n' > docker-compose.yml
  touch .env.example
  run bash -e -c "$(images_step local-environment)"
  assert_failure
  assert_output --partial "No image is named"
}

@test "the image of the database is found in every form in which YAML writes it" {
  local command form
  command=$(images_step local-environment | tail -n 1 | sed 's/ bash .*/ echo/')
  cd "$BATS_TEST_TMPDIR" || return 1
  touch .env.example
  for form in 'b:2' '"b:2"' "'b:2'" 'b:2 # a comment'; do
    printf 'services:\n  database:\n    image: %s\n  server:\n    image: a:1\n' "$form" > docker-compose.yml
    run bash -e -c "$command"
    assert_output "b:2"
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
        id: integration-tests
        env:
          SPRING_PROFILES_ACTIVE: json-logs
          TESTCONTAINERS_RYUK_DISABLED: 'true'
        run: ./gradlew integrationTest
TEXT
  )"
}

@test "ShellCheck finds no command whose failure Bash passes over: its output right in a test or in the text of another command, or a chain without pipefail" {
  # It looks at every script of the folder, also at a new one. It does not see a command that is the condition itself, one after case and one inside
  # $(( )): no script has the last two, and a failure of the first must choose the safe side: stop, ask again, run every check or say that the answer is
  # not known.
  run shellcheck --norc --enable=check-extra-masked-returns --include=SC2155,SC2312 --format=gcc "$(dirname "$FIND_IMAGE")"/*.sh
  assert_success
  assert_output ""
}

@test "the machines of the job Pipeline steps take every part of the broken copies once" {
  local parts
  parts=$(job_text pipeline-steps | sed -n 's/^          PARTS: \([1-9][0-9]*\)$/\1/p')
  assert_regex "$parts" '^[0-9]+$'
  assert_equal "$(job_head pipeline-steps | sed -n '/^    strategy:$/,/^        part: /p')" "$(printf '    strategy:\n      fail-fast: false\n      matrix:\n        part: [%s]' "$(seq -s ', ' "$parts")")"
}

@test "the machines of the mutation tests take every part once, and each report reaches the step that joins them" {
  local parts
  parts=$(job_text mutation | sed -n 's/^          PARTS: \([1-9][0-9]*\)$/\1/p')
  assert_regex "$parts" '^[0-9]+$'
  assert_equal "$(job_head mutation-parts | sed -n '/^    strategy:$/,/^        part: /p')" "$(printf '    strategy:\n      fail-fast: false\n      matrix:\n        part: [%s]' "$(seq -s ', ' "$parts")")"
  # build.gradle has a list of classes for each part.
  assert_equal "$(sed -n "/^		def shares = \[\$/,/^		\]\$/p" "$BUILD_FILE" | grep -c "^			'")" "$parts"
  assert_equal "$(step_text mutation-parts 'Save the report of this part')" "$(cat << 'TEXT'
      - name: Save the report of this part
        uses: actions/upload-artifact@v7
        with:
          name: mutation-part-${{ matrix.part }}
          path: build/reports/pitest
          if-no-files-found: error
          overwrite: true
TEXT
  )"
  assert_equal "$(step_text mutation 'Take the reports of the parts')" "$(cat << 'TEXT'
      - name: Take the reports of the parts
        uses: actions/download-artifact@v8
        with:
          pattern: mutation-part-*
          path: build/mutation-parts
TEXT
  )"
  assert_equal "$(step_text mutation 'Save the mutation report')" "$(cat << 'TEXT'
      - name: Save the mutation report
        if: always()
        uses: actions/upload-artifact@v7
        with:
          name: mutation-report
          path: build/reports/pitest
          overwrite: true
TEXT
  )"
}

@test "every class is in one part of the mutation tests, and the threshold is checked once" {
  # PIT says nothing about a class that no part has taken, so what it is told is compared word for word. Without a part a run takes all the classes
  # and checks the threshold itself; a part leaves out the classes of the parts before it, the last one takes all the others, and JoinMutation.java checks the threshold.
  assert_equal "$(sed -n "/^tasks.register('pitest', JavaExec) {\$/,/^}\$/p" "$BUILD_FILE" | grep -v '^	*//')" "$(cat << 'TEXT'
tasks.register('pitest', JavaExec) {
	description = 'Runs the mutation tests: changes the code in small ways and checks that the fast tests notice each change.'
	group = 'verification'
	dependsOn tasks.named('testClasses')
	classpath = configurations.pitest
	mainClass = 'org.pitest.mutationtest.commandline.MutationCoverageReport'
	javaLauncher = javaToolchains.launcherFor(java.toolchain)
	def testClasspath = sourceSets.test.runtimeClasspath
	def mainClasses = sourceSets.main.java.classesDirectory
	def sources = file('src/main/java')
	def classPathFile = layout.buildDirectory.file('tmp/pitest/classpath.txt')
	def reportDir = layout.buildDirectory.dir('reports/pitest')
	def mutationPart = providers.gradleProperty('mutationPart').orElse('')
	def mutationThreads = providers.gradleProperty('mutationThreads').orElse('2')
	inputs.files(testClasspath)
	inputs.property('mutationPart', mutationPart)
	inputs.property('mutationThreads', mutationThreads)
	outputs.dir(reportDir)
	doFirst {
		classPathFile.get().asFile.parentFile.mkdirs()
		classPathFile.get().asFile.text = testClasspath.files.join('\n')
		def shares = [
			'io.github.samitovaekaterina.ilp.materials.pdf.PdfBoxReader,io.github.samitovaekaterina.ilp.materials.pdf.PdfBoxReader$*',
			'io.github.samitovaekaterina.ilp.materials.pdf.*',
			'io.github.samitovaekaterina.ilp.*'
		]
		def names = (1..shares.size()).collect { number -> "${number}/${shares.size()}".toString() }
		def part = mutationPart.get()
		def place = part.isEmpty() ? shares.size() - 1 : names.indexOf(part)
		if (place < 0) {
			throw new GradleException("The mutation tests have the parts ${names.join(', ')}, not '${part}'.")
		}
		def leftOut = ['io.github.samitovaekaterina.ilp.IlpApplication', 'io.github.samitovaekaterina.ilp.*.model.*'] + (part.isEmpty() ? [] : shares.take(place))
		args '--classPathFile', classPathFile.get().asFile.path,
			'--mutableCodePaths', mainClasses.get().asFile.path,
			'--sourceDirs', sources.path,
			'--reportDir', reportDir.get().asFile.path,
			'--targetClasses', shares[place],
			'--excludedClasses', leftOut.join(','),
			'--targetTests', 'io.github.samitovaekaterina.ilp.*Test',
			'--excludedTestClasses', 'io.github.samitovaekaterina.ilp.ArchitectureTest',
			'--outputFormats', 'HTML,XML',
			'--timestampedReports=false',
			'--threads', mutationThreads.get(),
			'--thresholdPrecision', '6',
			'--mutationThreshold', part.isEmpty() ? '80' : '0'
	}
}
TEXT
  )"
}

@test "the broken copies are not tried when a file of tests has not passed on the real scripts" {
  local file name reports="$BATS_TEST_TMPDIR/reports" left
  assert_equal "$(step_text pipeline-steps 'Check that the tests fail on broken copies of the steps')" "$(cat << 'TEXT'
      - name: Check that the tests fail on broken copies of the steps
        id: broken-copies
        env:
          PART: ${{ matrix.part }}
          PARTS: 8
        run: bash .github/tests/broken-copies.sh
TEXT
  )"
  mkdir -p "$reports"/{fake-commands,run-rules} "$BATS_TEST_TMPDIR"/nothing/{copy,run-rules}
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
    done > "$reports/run-rules/report.xml"
    # A good report of another group beside a bad one does not help.
    if [[ "$left" = tests* ]]; then echo '<testsuite name="workflow.bats" tests="9" failures="0" errors="0" skipped="0" time="1">' > "$reports/fake-commands/report.xml"; fi
    name=workflow.bats
    if [[ "$left" = none ]]; then
      # Good reports in a file or a folder that no step writes do not stand in for the lost ones.
      for file in copy/report.xml copy/unrelated.txt run-rules/old.xml; do
        sed "s/my-workflow.bats/workflow.bats/" "$reports/run-rules/report.xml" > "$BATS_TEST_TMPDIR/nothing/$file"
      done
      reports="$BATS_TEST_TMPDIR/nothing" name=all-checks.bats
    fi
    run env REPORTS="$reports" timeout 20 bash "$BATS_TEST_DIRNAME/broken-copies.sh"
    assert_failure 1
    assert_output "The reports in build/pipeline-tests do not say that $name has passed on the real scripts, so the broken copies are not tried."
  done
}
