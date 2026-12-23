# The CI/CD pipeline

This document describes the pipelines of the two repositories of ILP, [ilp-backend](https://github.com/samitova-ekaterina/ilp-backend/tree/develop) and [ilp-frontend](https://github.com/samitova-ekaterina/ilp-frontend/tree/develop): what they do now, how to check each part, and what is being added.

The work goes on in the `develop` branch. The document shows the state of that branch and is updated after every step of the work.

## The tools and why they were chosen

| Tool | What it does | Why this one |
|---|---|---|
| GitHub Actions | Runs the checks and deploys the server | The code, the issues and the pull requests are already on GitHub; the result of the checks is shown in the pull request. In the back end the pipeline itself asks Render to deploy the image it published after the checks; in the front end Render reads the result of the checks to decide whether to deploy |
| Render | Hosts the application | Its servers are in the European Union, in Frankfurt. This is the first requirement. The project works with personal data, and Chapter V of the GDPR (Regulation (EU) 2016/679, Article 44) allows a transfer of personal data outside the EU only under additional conditions; the business analysis of the project therefore decided to store the data in the EU. Render also builds from the repository or runs a ready image from a registry, can deploy only after the checks have passed or when the pipeline asks it, and has a free service without a bank card |
| Neon | Hosts the PostgreSQL database | The same first requirement: the database is in Frankfurt, so the personal data is stored in the European Union. Neon also has a free plan without a time limit and without a bank card |
| SonarQube Cloud | Analyses the code of the back end: bugs, vulnerabilities, code smells | It is free for public repositories, reads Java and shows its verdict in the pull request. Only the source code is sent to it, and the repository is public; the default region of the service is the European Union |
| Grafana Cloud | Keeps the metrics of the application with a dashboard and two alerts, and the logs of the pipeline | Its free plan holds both, needs no server of our own and no bank card; the storage of the project is in the European Union, in Sweden. It takes the metrics in the open format OTLP, so the application is not tied to it |
| bats-core, with bats-support and bats-assert | Runs the tests of the shell scripts of the pipeline | The steps that look for the image and publish it are bash scripts, and a test of bash needs a runner of its own; bats-core is the usual one. It writes a JUnit report that the summary of the run reads. The versions are fixed in `checks.yml` and installed from npm, where a published version cannot be replaced. The installed tools are kept in the cache of GitHub Actions together with WireMock, so npm is asked only when the cache has no copy for these versions |
| WireMock | Plays the container registry in the tests of the step that looks for the image and of the shared rule that reads a checksum | The tests of the server already use WireMock 3.13.2; the pipeline takes the version from `build.gradle`, so one tool in one version serves both. The file is downloaded from Maven Central over HTTPS only, also after a redirect, and checked against the SHA-256 checksum published there; a failed download is tried again up to four times. The checked file is kept in the cache of GitHub Actions, so Maven Central is asked only when the cache has no file for this version: GitHub removes a cache that has not been used for more than seven days |

How the project handles personal data is described in [`personal-data.md`](database/personal-data.md). The text of the Regulation is on [EUR-Lex](https://eur-lex.europa.eu/eli/reg/2016/679/oj).

What was not chosen: Heroku, Koyeb and Fly.io ask for a bank card; the free credit of Railway would end before the defence; the free database of Render itself is deleted after 30 days; GitLab CI and Bitbucket Pipelines would mean moving the repositories; Jenkins needs its own server that runs all the time.

## The pipeline at a glance

Each repository has one pipeline file, `.github/workflows/checks.yml`: [back end](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/workflows/checks.yml), [front end](https://github.com/samitova-ekaterina/ilp-frontend/blob/develop/.github/workflows/checks.yml). In the back end a second, auxiliary file, [`send-logs.yml`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/workflows/send-logs.yml), runs after every run of the first one and sends its log to a separate storage, see [Observability](#observability).

```mermaid
flowchart LR
  start[Push, pull request or manual start] --> changes[Changed files, back end only]
  changes -- not only .md files --> codestyle[Code style]
  start -- front end --> codestyle
  codestyle --> build[Build]
  build --> tests[Tests and coverage]
  build --> mutation[Mutation tests, in the front end in six parts]
  build --> libraries[Libraries: licences and vulnerabilities]
  build --> e2e[End-to-end tests and accessibility, front end only, in six parts]
  build --> image[Container image, back end only]
  changes -- not only .md files --> pipelinesteps[Pipeline steps, back end only]
  changes -- only .md files: the checks of the code are skipped --> gate
  tests --> gate{All checks passed?}
  mutation --> gate
  libraries --> gate
  e2e --> gate
  image --> gate
  pipelinesteps --> gate
  gate -- yes, the code changed, on develop or a version tag --> publish[Publish the image, back end only]
  gate -- yes, only .md files --> mdend[The run ends: no image, no deployment]
  publish --> registry[(GitHub registry)]
  publish -- on develop --> deploy[Deploy to Render, back end only, one job at a time]
  deploy --> answers{The new version answers within 20 minutes?}
  answers -- yes --> developtag[The tag develop moves to the deployed image]
  developtag --> registry
  answers -- no --> red[The run is red and the tag develop stays; Render keeps the version before only if the new one does not start]
  gate -- yes, on develop, front end --> site[Render builds and deploys the site]
  gate -- no --> stop[No deployment]
```

The pipeline starts:

- on every push to the branch of a pull request into `develop` or `main`, a draft one included;
- on every push to `develop` and `main`, that is, after a merge, and in the back end for a version tag;
- by hand, with the button "Run workflow".

A push to a working branch starts nothing by itself: the pull request of the branch checks it, so the push has one run and not two. A branch gets its checks from the first push when its pull request is opened as a draft. While the branch has a conflict with its target, GitHub starts no run for the pull request: the conflict is solved first.

In the back end every run begins with the job Changed files. When the push or the pull request changes only `.md` files, the jobs that check the code are skipped, and All checks is green after Changed files alone; such a commit of `develop` gets no image. The run still starts every time, so the check that [the rule](#the-rule-for-develop-and-main) requires is always reported. In the front end every job runs for now.

## What each stage does and why

### Back end

| Job | What it does | Why |
|---|---|---|
| Changed files | Reads which files the push or the pull request changes: for a push, between the head of the branch before the push and the new head; for a pull request, from the commit where its branch left the target branch to its head, as GitHub shows them. When every changed file is a `.md` file, the jobs Code style and Pipeline steps are skipped, and with them every job that waits for them. A moved file counts with both its names, and only the ending `.md` in lower case counts. A manual start, a version tag, a new branch, a head before the push that is missing from the history, a commit without changed files and a failure of git mean a full run. The log lists the changed files; the summary of the run says whether the checks of the code run, and why. The script is [`changed-files.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/changed-files.sh) | A change of the documentation does not wait several minutes for the checks of the code. A filter of the paths in the trigger is not used: it would not start the run at all, and the check that the rule requires would stay waiting |
| Code style | Checks the code format with Spotless (`./gradlew spotlessCheck`) | The cheapest check goes first: when it fails, Build and the jobs that wait for Build are skipped. Pipeline steps runs anyway, since it needs no build, and All checks fails |
| Build | Compiles and assembles the application (`./gradlew assemble`) | The application is not tested until it builds |
| Tests and coverage | Runs the unit tests, takes the image of PostgreSQL and runs the integration tests with a real PostgreSQL in a container, checks that the tests cover at least 80 % of the lines (JaCoCo), then sends the code and the coverage report to SonarQube Cloud. In a pull request the step waits for the verdict of the analysis, and a negative verdict fails the run. Then the job asks SonarQube Cloud for the new issues of the pull request ([`new-issues.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/new-issues.sh)): one new issue is enough to fail the run, and the log lists up to 100 of them with the rule, the file and the line. An issue that is accepted in SonarQube Cloud is not counted. A failed request and an answer that is not one JSON object are tried again, five times in all. When the service still does not answer, answers about another pull request, or leaves out the count, the list or its number, the run fails too, and the log shows the issues that were read. The questions name the pull request and not the analysis, and the service answers by its last one, so the runs of one pull request do this job in turn: after a successful analysis a run reads its own result. After a failed analysis the service may still answer by an earlier commit; the summary says so, and the run is red anyway. In `develop` the report is only sent: the summary of the run gives a link to the page with the verdict | The tests show that the code works; the threshold does not let the coverage fall; the analysis reads the code itself and finds what the tests cannot see. The verdict alone lets single issues pass, because the quality gate judges ratings and percentages; a gate with conditions of its own needs a paid plan |
| Mutation tests | Changes the code in small ways and checks that the tests notice each change (PIT, threshold 80) | Shows that the tests check the behaviour and do not only run the lines |
| Libraries: licences and vulnerabilities | Checks the licences of the libraries, builds the application file and scans the libraries inside it with Trivy; a critical vulnerability fails the run. The log and the summary name each one: its number, the library, the version and the version that fixes it ([`critical-libraries.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/critical-libraries.sh)) | A library with a wrong licence or a known critical vulnerability must not reach the deployed application |
| Container image | Takes the images that the `Dockerfile` starts from and builds the Docker image in every run that checks the code, from the application file that the job Build saved: the application is not built a second time inside Docker. Then it starts the image once without settings: the application must begin to start and then stop, with no class missing. After a push to `develop` it keeps the built image for the job Publish the image | A broken recipe or an image that does not start shows before merging; the published image holds the application file built once in the same run as the checks |
| Pipeline steps | Tests the scripts of the jobs Publish the image and Deploy to Render, [`find-image.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/find-image.sh), [`publish-image.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/publish-image.sh), [`choose-image.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/choose-image.sh), [`deploy.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/deploy.sh) and [`move-develop-tag.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/move-develop-tag.sh), and the rules they share for the answers of the registry, [`registry.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/registry.sh), in two layers. The first layer runs the shared rules one answer per test, by the tables in [The answers of the registry](#the-answers-of-the-registry), and the scripts that talk to the registry with a fake `docker` command through every kind of answer of the registry: the image exists, the tag does not exist, a refusal (401, 403), too many requests (429), a failure (503), an error without a clear message, an image shown without a checksum, another checksum after a write, a failed write, and an answer that changes at the second question. Each prepared answer is about one address, so a question about another image fails the test, also a test that waits for a failure. For the choice of the image to deploy the first layer also runs orders of commits: a newer commit without an image and a run of an older commit that ends late; for the tag `develop`, a tag that already names the deployed image. The script that deploys runs with a fake `curl`, which plays Render and the server, and with a fake clock: a new version that answers at once, later or not within 20 minutes, a request that Render accepts only after the retries of `curl`, a server that does not answer or answers with a page that is not JSON, an answer with an HTTP error, a cut transfer or text after the JSON, answers that take time up to the end of the 20 minutes and past it, a question that `curl` starts late and that ends exactly at the end or after it, a service that already runs the commit, a refusal of Render, a missing or wrong deploy address and an overall health that is down; the deploy address never appears in the log. The first layer also runs [`pull-images.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/pull-images.sh) through a refusal of Docker Hub and of both registries, and [`new-issues.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/new-issues.sh) with a fake `curl` that plays SonarQube Cloud: no new issues, issues that show in only one of its two answers, a pull request it does not know, a refusal, a cut answer, an answer that is not one JSON object, answers that contradict each other and answers in which a part is missing. The steps of the workflow that call `pull-images.sh`, `new-issues.sh` and `critical-libraries.sh` and the job All checks are compared with their expected text, conditions and values included, and with their place in the job. The whole workflow is compared with its outline, [`workflow-outline.txt`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/tests/workflow-outline.txt): every job and step in its order, with its conditions, its shell, its variables and all its commands, so a condition that moves to another step fails a test too; the outline leaves out the comments, the settings of the actions and their versions, and [`workflow-outline.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/tests/workflow-outline.sh) writes it again after an intended change ([`workflow.bats`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/tests/workflow.bats)). The second layer runs the script that looks for the image and the shared rule that reads a checksum with the real `docker buildx` against WireMock, which plays the registry on the machine of the job, so the real messages and descriptions of the tool are checked too; a request for which a test prepared no answer fails the test. It also builds an image with the real `docker` from an image that is on the machine while its registry does not answer. The scripts of the jobs Changed files and All checks, [`changed-files.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/changed-files.sh) and [`all-checks.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/all-checks.sh), are tested apart: the first one on a real git repository in the folder of the test, through pushes and pull requests of only `.md` files and of `.md` files with code, moved, removed and oddly named files, a commit without changes, a new branch, a missing commit, a tag and a manual start; the second one with the results of the jobs written the way GitHub gives them. With them run the tests of [`critical-libraries.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/critical-libraries.sh), on prepared reports of Trivy, and of the rows about new issues and vulnerabilities in the summary. The two scripts that send the logs of a run, [`take-logs.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/take-logs.sh) and [`send-logs.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/send-logs.sh), run with a fake `curl` that plays GitHub and the storage: a log that comes late or not at all, a cut list of the jobs, lines of several jobs in the order of the time, a line that is too long, a long log in parts and a refusal of the storage; the second workflow file is compared with an outline of its own. Then the job breaks copies of the scripts, of the program that writes the summary and of the workflow files on purpose, one mistake per copy, four copies at a time, and checks that the tests fail on every broken copy. Before that it reads in the reports of the job that every file of tests has passed on the real scripts, without a skipped test: a test that fails always would look like a catch. A copy that could not be made, or whose tests did not run to the end, is reported as not checked, in the log and in the summary, and fails the job like a copy that the tests miss. The first layer needs no WireMock and runs before it is downloaded; when WireMock cannot be had, the second layer does not run, and the summary of the run says so | A refusal or an unclear answer of the registry must never be taken for "no image": a push after it could replace a published image, and the tag `develop` could stop on an older image. A mistake in the deployment could leave the tag `develop` on an image that did not start, or put the deploy address with its key into the log. A mistake in the choice of the jobs or in the rule of All checks could let code reach `develop` without its checks. The tests show that the scripts keep these rules, and the broken copies show that the tests can fail |
| All checks | Is green when every job before it is green. When the job Changed files found only `.md` files, it is green when Changed files is green and every other job was skipped; a job that ran anyway fails it. The script is [`all-checks.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/all-checks.sh) | One job tells whether the whole run is green; a skipped job counts only where the job Changed files chose to skip it |
| Publish the image | Runs only after All checks is green, after a push to `develop` that changes more than `.md` files or for a version tag like `v0.1.0`. In `develop` it pushes the image built by this run to the GitHub registry, tagged with the commit hash; if the image of this commit is already there, it is kept. Before a push the job asks the registry for the image of the commit: it pushes only when the registry answers that the tag does not exist, that is, when `docker buildx imagetools inspect` prints the line `ERROR: <the address of the image of the commit>: not found`; the job prints the version of `docker buildx` in its log. After a refusal to show the image or any other failure, the job asks twice more and then fails without a push, so a rerun never replaces a published image. The tag `develop` is set by the next job. A version tag is set on a commit of `develop` that has an image: it adds the version to the image already published for that commit, and the job checks that the checksum stays the same. A tag on a commit without a published image, or a tag that starts with `v` but is not a version like `v0.1.0`, fails the job. What the job does with each answer of the registry, and what the log and the summary say when it stops after a write began, is in [The answers of the registry](#the-answers-of-the-registry) | Only a commit whose checks are all green reaches the registry. Only this job may push images to the registry; the next job writes only the tag `develop` |
| Deploy to Render | Runs after the job Publish the image, only after a push to `develop`, one job at a time: GitHub runs the jobs of its concurrency group one after another and replaces a waiting job with a newer one. First the job chooses the image ([`choose-image.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/choose-image.sh)): it takes the newest commits of `develop` itself, newest first, at most 30, and asks the registry about them one by one, the same way as before a push, until it finds a commit whose image is there; only a commit whose checks are all green and that changes more than `.md` files has an image. Then it asks Render to deploy that image by its checksum through the deploy address of the service, a secret of the GitHub environment `deployed` ([`deploy.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/deploy.sh)); when the service already runs that commit, Render is not asked again. Each try waits at most a minute for the answer; answers 408, 429, 500, 502, 503 and 504, a timeout and a refused connection are tried three more times by `curl`, 30 seconds apart or after the pause that Render asks for in the header `Retry-After`, and no try starts later than five minutes after the first one; a request that Render still does not confirm fails the job. Then the job asks the server every 30 seconds, for up to 20 minutes from the moment Render accepted the request, until `/actuator/info` names the commit and `/actuator/health/readiness` answers `UP`. An answer counts only when curl ends without an error, the HTTP code is 200 and the answer is one JSON object; every question waits at most 20 seconds and no longer than the time left, the last pause ends with the 20 minutes, and an answer that still ends after them, because `curl` started the question late, does not count ([the answers of the server](#the-answers-of-the-server-during-a-deployment)). Otherwise the job fails; Render keeps the version before only when the new one does not start. Only after that the job sets the tag `develop` on the deployed image by its checksum and checks that the tag names it ([`move-develop-tag.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/move-develop-tag.sh)); when the tag already names it, nothing is written. The job belongs to the GitHub environment `deployed`: GitHub gives the deploy address only to a job of `develop` and lists every deployment of the server on [the page of the deployments](https://github.com/samitova-ekaterina/ilp-backend/deployments). The overall health of the server goes to the summary and does not decide the job: from step 4 on it holds the check of the file storage. The summary of the run says which image was chosen, whether Render was asked, after how many seconds the new version answered, the overall health and whether the tag `develop` was moved; the answers of the registry and what the job does with each are in [The answers of the registry](#the-answers-of-the-registry) | The pipeline itself checks that the new version has started, and the tag `develop` always names an image that has started on Render: when Render restarts the service on another machine, its documentation does not say whether it takes the image by the tag or by the checksum of the last deployment, and a deployment that failed must not come back that way. A late run of an older commit or a red newer commit does not deploy an older image. The deploy address holds a key, so only the job that deploys, and only in `develop`, gets it |

The job Changed files comes first. The jobs Tests and coverage, Mutation tests, Libraries and Container image run at the same time, after the build; the job Pipeline steps starts right after Changed files, because it needs no build. When two runs of one pull request overlap, the job Tests and coverage of one waits until the other has finished it. The job All checks waits for all of them, the job Publish the image comes after it, and the job Deploy to Render after that.

#### Where the images from Docker Hub come from

Docker Hub counts the downloads without an account by the address of the machine, and the machines of GitHub are shared, so it can refuse an image although this project has downloaded little. The jobs Tests and coverage and Container image therefore take the images they need before they use them ([`pull-images.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/pull-images.sh)): `postgres` for the tests and `eclipse-temurin` for the image of the application. Each is asked from Docker Hub first and, after a refusal, from Amazon ECR Public, where Docker publishes the same official images; the job then gives it its usual name. When both refuse, the job fails. The names are read from the files that use them, `TestDatabase.java` and the `Dockerfile`, so a new version is written in one place. Only official images are taken this way: an image of another owner is not in that part of the second registry.

Testcontainers starts one more container from Docker Hub, Ryuk, which removes the containers of the tests when the tests end. In the pipeline it is switched off (`TESTCONTAINERS_RYUK_DISABLED`), because GitHub removes the whole machine after the job; on the computer of a developer it works as before.

#### The answers of the registry

The jobs Publish the image and Deploy to Render read every answer of the registry by the rules of one file, [`registry.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/registry.sh), and write every tag through it; the lookup before a push takes from it the rule for a missing tag. No script reads an answer by rules of its own. The tests of the job Pipeline steps go through these tables answer by answer.

When a job asks the registry:

| Answer of the registry | The lookup of the image of a commit | The checksum of an image to publish, to deploy or to tag | Where the tag `develop` stands |
|---|---|---|---|
| The image is shown with a checksum: `sha256:` and 64 hexadecimal signs | The image exists | The checksum is used | Compared with the image to tag: when they are the same, nothing is written |
| Exactly the line `ERROR: <address>: not found` of `docker buildx` | The image is missing: it is pushed, or the next older commit of `develop` is asked | Unclear: the job stops | There is no tag yet: the write creates it |
| The image is shown without such a checksum | The image exists; the checksum read right after it stops the job | Unclear: the job stops | Unclear: the job stops before the write |
| A refusal, another error or a broken connection | Asked again, three questions 30 seconds apart; then the job stops | Unclear: the job stops | Unclear: the job stops before the write |

When a job writes to the registry: the image of a commit after a push to `develop`, a version for a version tag, and the tag `develop`. Just before the write the job marks its start in the output of the step; from then on the write may have passed, so the summary no longer says "not published" or "not moved".

| What happens | The job | The log | The summary of the run |
|---|---|---|---|
| The job stops before the write | Fails | What was not read or not answered | For the image and a version: the reason, or "failed"; for the tag `develop`: not moved |
| The write fails | Fails | The write failed, and it is not known whether it passed | Not confirmed |
| After a write of a tag, the registry does not show it: an error, or the answer that there is no such tag | Fails | The tag was written, but the registry did not show it; whether it names the image is not known | Not confirmed |
| After a write of a tag, the registry shows it without a checksum | Fails | The tag was written, but the registry showed it without a checksum; whether it names the image is not known | Not confirmed |
| After a write of a tag, the registry shows another checksum | Fails | The tag does not name the image, and the address it names | Not confirmed |
| After a write of a tag, the registry shows the same checksum | Succeeds | The tag names the image now | The version is added, or the tag `develop` was moved |
| After a push, the checksum of the image is not read | Fails | The checksum of the image was not read | Not confirmed |
| After a push, the checksum is read | Succeeds | The address of the image | The address, tagged with the commit |

#### The answers of the server during a deployment

The job Deploy to Render asks the server `/actuator/info`, `/actuator/health/readiness` and, when the new version answers, `/actuator/health` ([`deploy.sh`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/deploy.sh)). An answer is read only when curl ends without an error, the HTTP code is the expected one and the answer is exactly one JSON object. Every question waits at most 20 seconds and no longer than the time left, and the last pause ends with the 20 minutes. A question that `curl` starts late on a busy machine can still end after them, so the job checks the time once more after the answer, and such an answer does not count.

| Answer of the server | `/actuator/info` | `/actuator/health/readiness` | `/actuator/health` |
|---|---|---|---|
| No answer, a timeout or a cut transfer | Before the request to Render: Render is asked; while waiting: asked again after the pause | Asked again after the pause | Reported as not read |
| An HTTP code other than 200 | The same | The same, also 503 with `UP` inside | 503 with one JSON object is read, since Spring Boot answers 503 for `DOWN`; another code: not read |
| Not exactly one JSON object: a page, an empty answer, text after the JSON | The same | The same | Not read |
| One JSON object that names another commit or none, or readiness that is not `UP` | The same | The same | - |
| One JSON object that names the chosen commit, and readiness `UP` | Before the request to Render: Render is not asked again; while waiting: the new version answers | The new version answers, and the tag `develop` moves | Reported, not judged |
| The same answer, but it ends after the 20 minutes because `curl` started the question late | Readiness is not asked, the job fails | Does not count: the job fails, the tag `develop` stays | - |

The number of the deployment from the answer of Render goes to the log and the summary only when that answer is one JSON object and the number has the form `dep-` with letters and digits.

#### What the tests of the pipeline steps do not show

WireMock gives only the answers that a test prepares; it does not repeat the registry of GitHub with its keys, its limits and the exact texts of its errors. The messages of `docker buildx` in the second layer are real, the answers of the registry are not. The scripts meet the real registry in the jobs Publish the image and Deploy to Render after a push to `develop`. The first layer runs the choice of the image to deploy for every order of commits, but never two jobs at the same time: that the deploy jobs run one at a time is done by GitHub through the concurrency group of the job, and no test of the steps can show it. The same holds for the runs of one pull request, which do the job Tests and coverage in turn. The fake `curl` plays Render, the server, SonarQube Cloud, GitHub and the storage of the logs only as the tests describe them: the real answer of the deploy address and the wait for a new version showed only in the first deployment by the pipeline, after a merge into `develop` on 15.12.2026. On the first attempt Render answered 404; after the address was replaced, the pipeline waited 201 seconds from the moment Render accepted the request until it confirmed that the new version was ready. The record is in [the defects found by tests](defects-found-by-tests.md). The retries of the request to Render are made by `curl` itself, and the fake one answers every call once: the tests check what the script does with the final answer, not the retries. That only `develop` may use the environment `deployed` is a setting of GitHub, recorded in [the settings made by hand](manual-settings.md); no test of the steps shows it either. What SonarQube Cloud really answers shows only in the run of a pull request, and what GitHub and the storage of the logs answer only in a run of `send-logs.yml`, after a merge. Amazon ECR Public is asked only after a refusal of Docker Hub, so a green run does not show that its images can be taken; the log says from which registry each image came.

### Front end

| Job | What it does | Why |
|---|---|---|
| Code style | Checks the code with ESLint, the style files with Stylelint and the format with Prettier | The cheapest checks go first |
| Build | Checks that the generated API types match the saved API description, checks the types and builds the application | The front end must agree with the API of the server before anything is tested |
| Tests and coverage | Runs the component tests and checks that they cover at least 80 % of the lines (Vitest) | The same reason as in the back end |
| End-to-end tests and accessibility | The six jobs "part 1" to "part 6" open the built application in three browser engines and two window sizes and run the end-to-end tests with an accessibility check (Playwright); this job joins their reports | Shows that the pages work for a user, not only as separate components. Six machines run a sixth of the tests each; this job joins their reports and fails when a part is not green, when a test that Playwright finds in the project is missing from the reports, or when it was run twice |
| Mutation tests | The six jobs "part 1" to "part 6" change the code of the files listed in [`stryker.config.json`](https://github.com/samitova-ekaterina/ilp-frontend/blob/develop/stryker.config.json), such as the requests, the messages and the access to the pages, in small ways and check that the tests notice (Stryker); this job joins their reports, fails when a file is missing or was checked twice, and compares the result of all the files with the threshold of 80 % | The same reason as in the back end; one machine would need several times longer |
| Libraries: licences and vulnerabilities | Checks the licences of the libraries that go into the application and runs `npm audit`; a critical vulnerability fails the run | The same reason as in the back end |
| All checks | Is green only when every other job is green | The same reason as in the back end |

Both pipelines keep the downloaded libraries between runs: the Gradle cache for the back end, the npm cache and the browsers of the tests for the front end.

The jobs Code style, Tests and coverage, Mutation tests and Libraries, in the back end also Changed files, Container image, Pipeline steps, Publish the image and Deploy to Render and in the front end also End-to-end tests and accessibility, write their results to the first page of the run, also when they fail: which jobs the changed files leave to run, the numbers of the tests, the coverage of lines, the verdict of the analysis and the new issues of a pull request, the results of the code style checks, the detected mutants, the licences and the vulnerabilities, the time of the image build and whether the image started, the numbers of the tests of the pipeline steps and of the broken copies they caught, the address of the image in the registry with its checksum or the reason why the image was not published, which image was deployed, whether Render was asked, after how many seconds the new version answered, the overall health of the server and whether the tag `develop` was moved. The tables are written by a short script of each repository: [`RunSummary.java`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/scripts/RunSummary.java) in the back end and [`write-summary.mjs`](https://github.com/samitova-ekaterina/ilp-frontend/blob/develop/scripts/write-summary.mjs) in the front end. In the back end these jobs also print the same table in their log. A row that shows how a step ended says cancelled for a step that was stopped while it ran and not run for a step that did not start; the rows of the image and of the tag `develop` say whether a write was confirmed, and the rows of the tests give their numbers.

## The artifacts

Every run that checks the code saves what it has built and its reports; they are in the block "Artifacts" at the bottom of the page of a run.

| Repository | Artifact | What is inside |
|---|---|---|
| ilp-backend | `application` | The application file built by the run |
| ilp-backend | `test-and-coverage-reports` | The reports of the unit and integration tests and the coverage report |
| ilp-backend | `mutation-report` | The report of the mutation tests |
| ilp-backend | `library-reports` | The licence report and the Trivy report |
| ilp-backend | The image `ghcr.io/samitova-ekaterina/ilp-backend` | Kept in the GitHub registry, not in the block Artifacts: [the page of the image](https://github.com/samitova-ekaterina/ilp-backend/pkgs/container/ilp-backend). Every commit of `develop` whose checks are green and that changes more than `.md` files gets an image tagged with the commit hash; a tag like `v0.1.0` adds the version to the image of its commit. One tag moves: `develop` names the image that runs on Render; the job Deploy to Render sets it after the new version answers. The tag `latest` is not used, and images are not deleted |
| ilp-backend | `image` | The built image as a file, only after a push to `develop`; kept for one day. The job Publish the image takes it only when the registry has no image of this commit, so a rerun after the image is published does not need it |
| ilp-frontend | `site` | The built site, the folder `dist` |
| ilp-frontend | `test-and-coverage-reports` | The reports of the component tests and the coverage report |
| ilp-frontend | `end-to-end-report` | The report of the end-to-end tests, all six parts together |
| ilp-frontend | `mutation-report` | The report of the mutation tests: `mutation.json` is about all the files, the page to read is divided into `part-1.html` to `part-6.html` |
| ilp-frontend | `end-to-end-part-1` to `end-to-end-part-6`, `mutation-part-1` to `mutation-part-6` | The reports of the parts, from which the two reports above are joined |
| ilp-frontend | `library-reports` | The licence report and the full list of `npm audit` |

The Docker image of the server is built from a two-stage [`Dockerfile`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/Dockerfile): the first stage splits the application file of the job Build into the layers of Spring Boot, the libraries apart from the code, the second holds only Java 25 and those layers and runs as an ordinary user. The pipeline builds this image in every run that checks the code and, when all checks are green, keeps the image of every commit of `develop` that changes more than `.md` files in the registry. Render builds nothing for the server: [`render.yaml`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/render.yaml) describes a service that runs a ready image, and the job Deploy to Render gives Render the image from the registry by its checksum.

## Observability

What is watched, where it is kept and what it looks like is described here; the settings are in [the settings made by hand](manual-settings.md).

### The metrics of the server

The application measures itself with Micrometer, a library of Spring Boot, and once a minute sends the values to Grafana Cloud in the format OTLP, over HTTPS. Grafana keeps them in a storage that is compatible with Prometheus. The sending is switched on by the setting `ILP_METRICS_ENABLED` only on Render; on the computer of a developer and in the tests it is off. When Grafana does not answer, the application goes on working: the values are sent in a thread of their own, with short time limits.

- Every value carries the name of the application (`job`), the environment (`deployment_environment_name`) and a random name of the start of the server (`instance`): during a deployment two servers run at once, and their counters must not mix.
- The labels hold no personal data. A request is counted by the pattern of its address, like `/api/v1/groups/{id}`, not by the address itself. The check of a password against leaked ones puts the first five characters of the hash into the address it asks; its label is replaced by a constant text. Two tests go through the labels: `MetricLabelsIT` and `HibpLeakedPasswordServiceTest`.

### The dashboard and the alerts

The dashboard is the file [`monitoring/dashboard.json`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/monitoring/dashboard.json): the requests, the errors, the average time of an answer, the slowest addresses, the memory and the database connections. It is changed in the file and imported into Grafana again. The requests, the errors and the average time are counted over the last ten minutes, the same way as in the alerts, so the first request after a start is seen too. The health checks are left out of its requests and times: they are quick and frequent and would hide a slow page.

The alerts are the file [`monitoring/alert-rules.yaml`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/monitoring/alert-rules.yaml), in the format of Prometheus; Grafana imports it and sends a letter when an alert starts and when it ends.

| Alert | When it starts | What it leaves out |
|---|---|---|
| ManyServerErrors | The server gave three or more answers 500 and above in ten minutes | The health checks |
| SlowServer | The average time of an answer was above two seconds in ten minutes with at least ten requests | The health checks and the upload of a file, whose time depends on the file and on the connection of the user |

No data is not an alert: the free service on Render sleeps when nobody uses it. The rules have tests of their own, [`monitoring/alert-rules-test.yaml`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/monitoring/alert-rules-test.yaml); they are run by hand after a change of the rules, in the folder `monitoring`, with `promtool`, a program that comes with Prometheus: `promtool test rules alert-rules-test.yaml`. The pipeline does not run them.

### The logs of the pipeline

GitHub keeps the log of a run for 90 days, one job per page. After every run of the back end the workflow [`send-logs.yml`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/workflows/send-logs.yml) takes the logs of all its jobs and sends them to Grafana Cloud Logs, where they can be searched together; the free plan keeps them for 14 days. Each run is a stream of its own with the labels `repository`, `workflow`, `run` and `attempt`; every line also carries the name and the result of its job and the branch. For example, the lines with an error of one run:

```
{repository="ilp-backend", run="<the number of the run>"} |= "error"
```

- The workflow starts when a run ends and is not a part of it: a failure to send the logs does not turn the run red. It is an exception to the rule of one pipeline file: a run cannot send its own whole log before it ends.
- GitHub takes the file and the scripts from `develop`, whatever branch the run belongs to. A run of a pull request from a fork is not sent.
- The key only writes logs. It is a secret of the GitHub environment `logs`, which only `develop` may use, so the workflow file of another branch cannot read it; it is given to the one step that sends the logs, a step that runs no action of anyone else. GitHub hides the values of secrets in the logs before they are taken.

## The environments

| Environment | What it is | How it is created |
|---|---|---|
| Local | The computer of the developer | By hand, as the README files say |
| Test, inside a run | The integration tests start PostgreSQL 17.5 in a container; the end-to-end tests open the built front end | Created by the run and removed when it ends |
| Deployed | The server at `https://ilp-backend-7jv7.onrender.com` and the site at `https://ilp-frontend-apex.onrender.com` on Render; PostgreSQL 17 on Neon | Described in the file `render.yaml` of each repository and deployed from `develop`. For the server GitHub also keeps the environment `deployed`: only `develop` may deploy to it, it holds the deploy address, and [the page of the deployments](https://github.com/samitova-ekaterina/ilp-backend/deployments) lists each deployment |

The project keeps one deployed environment. The branch `main` receives the code with a release. A version tag is set on the commit of `develop` that goes into the release, or, when that commit changes only `.md` files, on the newest commit before it that has an image: only the commits of `develop` that change more than `.md` files have an image in the registry.

The environment `deployed` of GitHub was created with the commands below and is listed in [the settings made by hand](manual-settings.md). The value of its secret is typed when `gh secret set RENDER_DEPLOY_HOOK --env deployed` asks for it; it is never written to a file. The two other environments on the page of the repository, `feature/4-first-deploy - ilp-backend` and `trial/render-image - ilp-backend-trial`, were created by Render for earlier branches; the pipeline does not use them.

```
gh api -X PUT repos/samitova-ekaterina/ilp-backend/environments/deployed -F "deployment_branch_policy[protected_branches]=false" -F "deployment_branch_policy[custom_branch_policies]=true"
gh api -X POST repos/samitova-ekaterina/ilp-backend/environments/deployed/deployment-branch-policies -f name=develop -f type=branch
```

The environment `logs` of GitHub holds the key and the address of the storage of the logs. It is not a place of deployment: it is there so that only a job of `develop` can read the key. It was created in the same way as `deployed`, with two commands in which the name is `logs`.

## The deployment and what happens on an error

- The server is deployed by the pipeline: the job Deploy to Render runs only after the jobs All checks and Publish the image have passed, so a failed build or a failed test means no deployment, and a commit whose image did not reach the registry is not deployed. Render deploys the server on its own only in one case: when a change of `render.yaml` reaches `develop`, a sync of the Blueprint runs the image that the tag `develop` names, and that tag moves only after a successful deployment.
- The site is deployed by Render only when all checks of the commit have passed: the setting `autoDeployTrigger: checksPass` in `render.yaml` of the front end. A failed build or a failed test means no deployment.
- When the new version of the server does not answer within 20 minutes, the job Deploy to Render fails and the run is red; the tag `develop` stays on the image that ran before, and Render keeps the version before when the new one does not start. The job has a time limit of 40 minutes: up to six minutes for the request to Render with its tries, 20 minutes of waiting after Render accepts it, and a few minutes for the choice of the image and the tag. A test of the job Pipeline steps checks that the limit holds the request with its retries and the 20 minutes with ten minutes to spare, so neither the wait nor the retries can grow past the limit unnoticed.
- This way of deployment was tried before the switch on a temporary free service, created from a branch that is never merged, on 11, 12 and 14 December 2026 ([back end #462](https://github.com/samitova-ekaterina/ilp-backend/issues/462)). The trial showed that a free service of Render accepts a ready image from the registry and starts it; that a request to the deploy address with the checksum of an image deploys exactly that image; that a sync of the Blueprint deploys the image that `render.yaml` names, not the image of the last request, so `render.yaml` names the moving tag `develop`; and that a sync changes the kind of the service in both directions, from a ready image to a build and back, and the service keeps its ID and its address. The temporary service was removed on 14.12.2026; the results are in the comments of the issue.
- The setting `healthCheckPath: /actuator/health/liveness` tells Render which address shows that the new version of the server has started.
- The migrations of the database are applied by the application at start-up with Liquibase, before it begins to serve requests. Every migration has a rollback, and a test applies all migrations to an empty database, rolls back every migration from `0048` on, compares the structure with a database that never had them and applies them again.
- The free service stops after 15 minutes without requests, so the first request after a pause is slow.

## The rule for `develop` and `main`

A ruleset of GitHub protects the branches `develop` and `main` in both repositories. It is described by the file `.github/rulesets/green-pipeline.json`, the same in both: [back end](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/rulesets/green-pipeline.json), [front end](https://github.com/samitova-ekaterina/ilp-frontend/blob/develop/.github/rulesets/green-pipeline.json).

| Rule | What it means |
|---|---|
| A pull request is required, with no approvals | A change reaches `develop` or `main` only through a pull request. The project has one author, so no approval is required |
| The check All checks is required | A pull request can be merged only when the job All checks of the pipeline is green. Only a check reported by GitHub Actions counts |
| The branch is up to date | When the target branch has moved forward, the branch of the pull request takes its latest changes and passes the checks again |
| No deletion, no rewriting of the history | `develop` and `main` cannot be deleted, and a force push to them is refused |

The ruleset has no exceptions and applies to the owner too. The owner can switch it off in the settings of the repository: it protects against a mistake, it is not a lock.

The ruleset was created from the file with the command below; in the front end the name of the repository changes.

```
gh api -X POST repos/samitova-ekaterina/ilp-backend/rulesets --input .github/rulesets/green-pipeline.json
```

To change the rule, the file is edited and the ruleset is replaced from it: `gh api -X PUT repos/samitova-ekaterina/ilp-backend/rulesets/29049269 --input .github/rulesets/green-pipeline.json`. The number of the ruleset in the front end is 29049272.

### The trial

On 08.12.2026 a pull request with a test that fails on purpose was opened in each repository: [back end #519](https://github.com/samitova-ekaterina/ilp-backend/pull/519), [front end #289](https://github.com/samitova-ekaterina/ilp-frontend/pull/289). In both the job All checks was red and GitHub reported the pull request as blocked. An attempt of the owner to merge it was refused with the message "the base branch policy prohibits the merge". Both pull requests were closed without merging; the result is written as a comment in each, and their runs stay as examples of a failed run.

## Secrets and security

- The repositories contain no password, key or token. The file `render.yaml` holds only the names of the secret settings; their values are typed in the closed settings of Render. The README of the back end lists them.
- The pipeline of the back end uses three secrets, all kept in GitHub Secrets. The key that writes to the storage of the logs, `GRAFANA_LOGS_KEY`, is a secret of the GitHub environment `logs`: only a job of `develop` gets it, and it is given only to the step of `send-logs.yml` that sends them. The key of SonarQube Cloud, `SONAR_TOKEN`, is a secret of the repository and is given only to the step that runs the analysis; the step that reads the new issues asks the public page of the project and gets no key. The deploy address of the service on Render, `RENDER_DEPLOY_HOOK`, holds a key and is a secret of the GitHub environment `deployed`: GitHub gives it only to the job Deploy to Render in a run of `develop`, the job gives it only to the step that asks Render to deploy, a step that runs no action of anyone else, and it is never printed; the step checks its form before the first request. GitHub gives no secrets to a pull request from a fork, so the analysis is skipped for it and the summary of the run says why. The pipeline of the front end uses no secrets. Both pipelines have only the right to read the code; `send-logs.yml` also reads the logs of the runs. In the back end the jobs Publish the image and Deploy to Render also have the right to write to the registry; they log in with the key that GitHub creates for every run, so no secret is stored for it.
- Secret scanning and push protection of GitHub are on in both repositories.
- The libraries are checked in every run that checks the code: Trivy in the back end, `npm audit` in the front end, the licences in both. See [`library-checks.md`](library-checks.md).

## Declared in the criterion, where it is implemented, how to check

| Declared in the criterion | Where it is implemented | How to check | State |
|---|---|---|---|
| CI with at least 3 stages | `checks.yml`: Code style, Build, Tests and coverage, Mutation tests, Libraries; the front end also has End-to-end tests | Open any run in [back end](https://github.com/samitova-ekaterina/ilp-backend/actions) or [front end](https://github.com/samitova-ekaterina/ilp-frontend/actions): the jobs are shown as a graph | Done |
| Code checks: lint and format | Front end: ESLint, Stylelint, Prettier. Back end: the format check with Spotless and the static analysis with SonarQube Cloud | The job "Code style"; the step "Analyse the code with SonarQube Cloud" of the job "Tests and coverage"; [the project in SonarQube Cloud](https://sonarcloud.io/project/overview?id=samitova-ekaterina_ilp-backend) | Done |
| Build | `./gradlew assemble`; `npm run build` | The job "Build" | Done |
| Testing | Back end: unit tests, integration tests with a real PostgreSQL, coverage threshold 80 %, mutation tests; the scripts of the jobs Publish the image and Deploy to Render are tested by the job Pipeline steps. Front end: component tests with coverage threshold 80 %, end-to-end and accessibility tests in three browser engines, mutation tests | The jobs "Tests and coverage", "End-to-end tests and accessibility", "Mutation tests"; the reports are saved with the run | Done |
| CD, at least one type | Render: the server as a web service that runs the Docker image published by the pipeline, deployed by the job Deploy to Render; the front end as a static site | `render.yaml` in each repository; the job Deploy to Render in a run of `develop`; [the deployments of the server](https://github.com/samitova-ekaterina/ilp-backend/deployments); the public addresses above | Done |
| Starts on push, on pull request and by hand | `on: push` for `develop`, `main` and the version tags, `pull_request`, `workflow_dispatch` | The first lines of `checks.yml`; the button "Run workflow" | Done |
| Caching of dependencies | The Gradle cache for every job; the npm cache; the cache of the test browsers | The steps "Restore the libraries downloaded by earlier runs" and "Set up Node.js" | Done |
| Produce artifacts | The application file of the back end, the built site of the front end and the reports of tests, coverage, mutation tests, licences and vulnerabilities; the Docker image of the server | The block "Artifacts" on the page of a run; the image in [the GitHub registry](https://github.com/samitova-ekaterina/ilp-backend/pkgs/container/ilp-backend) | Done |
| The pipeline fails on build or test errors | Every job stops the run on an error | [A failed run of the front end](https://github.com/samitova-ekaterina/ilp-frontend/actions/runs/47309142705) | Done |
| Clear and readable stage logs | Every job and every step has a name in plain words; in the back end the jobs that write the summary of the run also print the same table in their log | The log of any job | Done |
| CI reports show the number of tests and the linter results | The jobs that check the code style, run the tests and check the libraries write a table with their results to the first page of the run | The first page of any run, below the graph of the jobs | Done |
| Cancel the deployment on a failed build | Back end: the job Deploy to Render runs only after the jobs All checks and Publish the image have passed. Front end: `autoDeployTrigger: checksPass` | The lines `needs` and `if` of the jobs Publish the image and Deploy to Render in `checks.yml` of the back end; `render.yaml` of the front end | Done |
| Check that the server started | The job Deploy to Render waits until `/actuator/info` names the deployed commit and `/actuator/health/readiness` answers `UP`; Render checks `healthCheckPath: /actuator/health/liveness` | The step "Deploy the image on Render and wait for the new version" in a run of `develop` and the row "New version answers" of its summary; `render.yaml` of the back end; [the address itself](https://ilp-backend-7jv7.onrender.com/actuator/health/liveness) | Done |
| Secrets in a protected store | The values of the application are in the closed settings of Render, the file holds only the names; the key of the code analysis, the deploy address and the key of the logs are in GitHub Secrets, the deploy address in the environment `deployed`, the key of the logs in the environment `logs` | The lines with `sync: false` in `render.yaml` of the back end; the lines with `secrets.SONAR_TOKEN` and `secrets.RENDER_DEPLOY_HOOK` in `checks.yml` and with `secrets.GRAFANA_LOGS_KEY` in `send-logs.yml` of the back end | Done |
| No secrets in code or YAML | The repositories hold no values; secret scanning and push protection are on | A search in the repositories | Done |
| Static security analysis | Back end: Trivy. Front end: `npm audit`. Licence checks in both | The job "Libraries: licences and vulnerabilities" | Done |
| Pipeline documentation | This document | | The first version |

## The maximum requirements: the state and the plan

The work goes for two complete directions: Quality Gates and Observability. For the other directions the table shows what already works; their remaining items are not planned.

| Direction | Item | State |
|---|---|---|
| Advanced CD | Automatic database migration in CD | Done: the application applies the migrations at start-up, before it begins to serve requests |
| Advanced CD | Zero downtime deploy | Not planned |
| Advanced CD | Rollback mechanisms | Not planned |
| Advanced CD | Blue/Green deployment | Not planned |
| Advanced CD | Canary releases | Not planned: the application runs as one instance on a free plan, so there is no share of the traffic to send to a new version |
| Containerization and Orchestration | Docker multi-stage build | Done |
| Containerization and Orchestration | Docker Compose with multiple services | Not planned: the local start is described in the README files |
| Containerization and Orchestration | Kubernetes: Deployments, Services, Ingress, automatic deployment through CI | Not planned: the hosting platform is Render |
| Observability | Grafana, Prometheus | Done for the server: the application sends its metrics to Grafana Cloud, whose storage is compatible with Prometheus; the dashboard and two alerts are files of the repository, see [Observability](#observability) |
| Observability | Elastic Stack | Planned in a small form: a local stand for searching the log of the application |
| Observability | CI/CD logs in a separate storage | Done for the back end: the log of every run goes to Grafana Cloud Logs, see [Observability](#the-logs-of-the-pipeline). The front end follows |
| Observability | Auto-tagging containers with versions | Partly done: every image from `develop` is tagged with the commit hash, and the moving tag `develop` names the one that runs on Render. A tag like `v0.1.0` on a commit of `develop` adds the version to the image of that commit; the first version tag is set when the deployment from the registry works |
| Observability | Slack/Teams/Discord notifications | Planned: Teams |
| Quality Gates | SonarQube or SonarCloud analysis; code smells, bugs, vulnerabilities | Done for the back end: SonarQube Cloud analyses every pull request into `develop` from this repository and every push to `develop`, except when only `.md` files change; in a pull request a negative verdict or one new issue fails the run. The analysis reads the Java code, the tests and the pipeline files; the migrations and the settings files of the application are outside it. Of the five findings of the first analysis one is fixed and four are marked in the code as deliberate, each with its reason. The front end is checked by ESLint, Stylelint and Prettier in every run |
| Quality Gates | Test coverage > 70 % | Done: the threshold is 80 % in both repositories |
| Quality Gates | Successful pipeline required | Done on 08.12.2026: a ruleset on `develop` and `main` in both repositories requires the green job All checks; see [the rule](#the-rule-for-develop-and-main) |
| Quality Gates | Code review required | The project has one author, so GitHub cannot ask another person for an approval. Every change goes through a pull request, which the ruleset of `develop` and `main` requires, and is reviewed before merging; the fixes made after a review are visible in the commit messages |
| Infrastructure as Code | Terraform, Pulumi, Ansible | Not planned: the services are described in `render.yaml`, the infrastructure file of the platform itself, and the project has no machines to configure |
| Infrastructure as Code | Automated environment creation | Partly done: the test environment is created by every run that checks the code and removed when it ends; the deployed services are created from `render.yaml`; the environment `deployed` of GitHub is created by the commands in [the environments](#the-environments) |
| Infrastructure as Code | Versioned environments | Partly done: `render.yaml`, `Dockerfile`, the pipeline files, the rulesets of the branches, the migrations and the versions of the tools are in the repositories. The settings made by hand are recorded in [`manual-settings.md`](manual-settings.md); the list grows with every step |

## What is being added

Each step is an issue with sub-issues. All of them are in the milestone CI/CD: [ilp-backend](https://github.com/samitova-ekaterina/ilp-backend/milestone/13) and [ilp-frontend](https://github.com/samitova-ekaterina/ilp-frontend/milestone/13). The issues closed there as not planned belong to the steps that were dropped when the work was narrowed to two directions.

| Step | What will appear | Issues |
|---|---|---|
| 1. Order in the repositories | Done on 07.12.2026: `develop` is the default branch; the Render Blueprints are linked to `develop`; both settings are in the list of settings made by hand | [back end #428](https://github.com/samitova-ekaterina/ilp-backend/issues/428), [front end #252](https://github.com/samitova-ekaterina/ilp-frontend/issues/252) |
| 2. Run summary and the final check | Done on 08.12.2026: the jobs that check the code style, run the tests and check the libraries write their results to the first page of the run; the build is saved as an artifact; the job All checks is green only when every other job is green | [back end #424](https://github.com/samitova-ekaterina/ilp-backend/issues/424), [front end #256](https://github.com/samitova-ekaterina/ilp-frontend/issues/256) |
| 3. Rule for the branches | Done on 08.12.2026: merging into `develop` and `main` only through a pull request with a green pipeline; the trial pull requests are linked in [the rule](#the-rule-for-develop-and-main) | [back end #432](https://github.com/samitova-ekaterina/ilp-backend/issues/432), [front end #260](https://github.com/samitova-ekaterina/ilp-frontend/issues/260) |
| 4. Static analysis of the code | Done on 08.12.2026: SonarQube Cloud analyses the code of the back end; the findings of the first analysis are reviewed | [back end #437](https://github.com/samitova-ekaterina/ilp-backend/issues/437) |
| 5. The image is built by the pipeline | Partly done: the image of the server is built in every run that checks the code; when all checks are green, the image of every commit of `develop` that changes more than `.md` files is pushed to the GitHub registry, tagged with the commit. The version tag waits for the first version | [back end #449](https://github.com/samitova-ekaterina/ilp-backend/issues/449) |
| 6. Deployment started by the pipeline | Done: after a push to `develop` with all checks green, the pipeline asks Render to run the image it published, by its checksum, waits until the new version answers and only then moves the tag `develop`; a change of only `.md` files skips the checks of the code and gets no image; the deploy address is a secret of the GitHub environment `deployed` | [back end #461](https://github.com/samitova-ekaterina/ilp-backend/issues/461) |
| 7. Metrics and logs | Done for the back end: the metrics, the dashboard and two alerts in Grafana Cloud; the logs of the pipeline in a separate storage. The logs of the pipeline of the front end are next | [back end #481](https://github.com/samitova-ekaterina/ilp-backend/issues/481), [front end #277](https://github.com/samitova-ekaterina/ilp-frontend/issues/277) |
| 8. Notifications | Messages about the pipeline in Teams | [back end #487](https://github.com/samitova-ekaterina/ilp-backend/issues/487), [front end #280](https://github.com/samitova-ekaterina/ilp-frontend/issues/280) |
| 9. Elastic stand | A local stand for searching the log of the application | [back end #496](https://github.com/samitova-ekaterina/ilp-backend/issues/496) |
| 10. Documentation | This document kept up to date; the list of settings made by hand | [back end #501](https://github.com/samitova-ekaterina/ilp-backend/issues/501), [front end #283](https://github.com/samitova-ekaterina/ilp-frontend/issues/283) |
