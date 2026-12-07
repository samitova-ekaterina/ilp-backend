# The CI/CD pipeline

This document describes the pipelines of the two repositories of ILP, [ilp-backend](https://github.com/samitova-ekaterina/ilp-backend/tree/develop) and [ilp-frontend](https://github.com/samitova-ekaterina/ilp-frontend/tree/develop): what they do now, how to check each part, and what is being added.

The work goes on in the `develop` branch. The document shows the state of that branch and is updated after every step of the work.

## The tools and why they were chosen

| Tool | What it does | Why this one |
|---|---|---|
| GitHub Actions | Runs the checks | The code, the issues and the pull requests are already on GitHub; the result of the checks is shown in the pull request; Render reads this result to decide whether to deploy |
| Render | Hosts the application | Its servers are in the European Union, in Frankfurt. This is the first requirement. The project works with personal data, and Chapter V of the GDPR (Regulation (EU) 2016/679, Article 44) allows a transfer of personal data outside the EU only under additional conditions; the business analysis of the project therefore decided to store the data in the EU. Render also builds from the repository, can deploy only after the checks have passed, and has a free service without a bank card |
| Neon | Hosts the PostgreSQL database | The same first requirement: the database is in Frankfurt, so the personal data is stored in the European Union. Neon also has a free plan without a time limit and without a bank card |

How the project handles personal data is described in [`personal-data.md`](database/personal-data.md). The text of the Regulation is on [EUR-Lex](https://eur-lex.europa.eu/eli/reg/2016/679/oj).

What was not chosen: Heroku, Koyeb and Fly.io ask for a bank card; the free credit of Railway would end before the defence; the free database of Render itself is deleted after 30 days; GitLab CI and Bitbucket Pipelines would mean moving the repositories; Jenkins needs its own server that runs all the time.

## The pipeline at a glance

Each repository has one pipeline file, `.github/workflows/checks.yml`: [back end](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/.github/workflows/checks.yml), [front end](https://github.com/samitova-ekaterina/ilp-frontend/blob/develop/.github/workflows/checks.yml).

```mermaid
flowchart LR
  start[Push, pull request or manual start] --> style[Code style]
  style --> build[Build]
  build --> tests[Tests and coverage]
  build --> mutation[Mutation tests]
  build --> libraries[Libraries: licences and vulnerabilities]
  build --> e2e[End-to-end tests and accessibility, front end only]
  tests --> gate{All checks passed?}
  mutation --> gate
  libraries --> gate
  e2e --> gate
  gate -- yes, on develop --> deploy[Render builds and deploys]
  gate -- no --> stop[No deployment]
  deploy --> health[Render checks that the new version answers]
```

The pipeline starts:

- on every push to any branch;
- on a pull request into `develop` or `main`;
- by hand, with the button "Run workflow".

## What each stage does and why

### Back end

| Job | What it does | Why |
|---|---|---|
| Code style | Checks the code format with Spotless (`./gradlew spotlessCheck`) | The cheapest check goes first; the other jobs do not start when it fails |
| Build | Compiles and assembles the application (`./gradlew assemble`) | Nothing is tested until the code builds |
| Tests and coverage | Runs the unit tests and the integration tests with a real PostgreSQL in a container, then checks that the tests cover at least 80 % of the lines (JaCoCo) | The tests show that the code works; the threshold does not let the coverage fall |
| Mutation tests | Changes the code in small ways and checks that the tests notice each change (PIT, threshold 80) | Shows that the tests check the behaviour and do not only run the lines |
| Libraries: licences and vulnerabilities | Checks the licences of the libraries, builds the application file and scans the libraries inside it with Trivy; a critical vulnerability fails the run | A library with a wrong licence or a known critical vulnerability must not reach the deployed application |

The last three jobs run at the same time, after the build.

### Front end

| Job | What it does | Why |
|---|---|---|
| Code style | Checks the code with ESLint, the style files with Stylelint and the format with Prettier | The cheapest checks go first |
| Build | Checks that the generated API types match the saved API description, checks the types and builds the application | The front end must agree with the API of the server before anything is tested |
| Tests and coverage | Runs the component tests and checks that they cover at least 80 % of the lines (Vitest) | The same reason as in the back end |
| End-to-end tests and accessibility | Opens the built application in three browser engines and two window sizes and runs the end-to-end tests with an accessibility check (Playwright) | Shows that the pages work for a user, not only as separate components |
| Mutation tests | Changes the code of the request layer in small ways and checks that the tests notice (Stryker, threshold 80) | The same reason as in the back end |
| Libraries: licences and vulnerabilities | Checks the licences of the libraries that go into the application and runs `npm audit`; a critical vulnerability fails the run | The same reason as in the back end |

Both pipelines keep the downloaded libraries between runs: the Gradle cache for the back end, the npm cache and the browsers of the tests for the front end.

## The artifacts

Every run saves its reports; they are in the block "Artifacts" at the bottom of the page of a run.

| Repository | Artifact | What is inside |
|---|---|---|
| ilp-backend | `test-and-coverage-reports` | The reports of the unit and integration tests and the coverage report |
| ilp-backend | `mutation-report` | The report of the mutation tests |
| ilp-backend | `library-reports` | The licence report and the Trivy report |
| ilp-frontend | `test-and-coverage-reports` | The reports of the component tests and the coverage report |
| ilp-frontend | `end-to-end-report` | The report of the end-to-end tests |
| ilp-frontend | `mutation-report` | The report of the mutation tests |
| ilp-frontend | `library-reports` | The licence report and the full list of `npm audit` |

The Docker image of the server is built from a two-stage [`Dockerfile`](https://github.com/samitova-ekaterina/ilp-backend/blob/develop/Dockerfile): the first stage builds the application file with Gradle, the second holds only Java 25 and that file and runs as an ordinary user. Now Render builds this image. Building the image in the pipeline and keeping it in a registry is being added, and so is saving the built front end.

## The environments

| Environment | What it is | How it is created |
|---|---|---|
| Local | The computer of the developer | By hand, as the README files say. Starting everything with one command is being added |
| Test, inside a run | The integration tests start PostgreSQL 17.5 in a container; the end-to-end tests open the built front end | Created by the run and removed when it ends |
| Deployed | The server at `https://ilp-backend-7jv7.onrender.com` and the site at `https://ilp-frontend-apex.onrender.com` on Render; PostgreSQL 17 on Neon | Described in the file `render.yaml` of each repository and deployed from `develop` |

A separate staging environment and a production environment fed from `main` are being added.

## The deployment and what happens on an error

- Render deploys a commit only when all its checks have passed: the setting `autoDeployTrigger: checksPass` in both `render.yaml` files. A failed build or a failed test means no deployment.
- The setting `healthCheckPath: /actuator/health/liveness` tells Render which address shows that the new version of the server has started.
- The migrations of the database are applied by the application at start-up with Liquibase, before it begins to serve requests. Every migration has a rollback, and a test applies all migrations to an empty database and rolls the last one back.
- The free service stops after 15 minutes without requests, so the first request after a pause is slow.

## Secrets and security

- The repositories contain no password, key or token. The file `render.yaml` holds only the names of the secret settings; their values are typed in the closed settings of Render. The README of the back end lists them.
- The pipelines use no secrets now and have only the right to read the code.
- Secret scanning and push protection of GitHub are on in both repositories.
- The libraries are checked in every run: Trivy in the back end, `npm audit` in the front end, the licences in both. See [`library-checks.md`](library-checks.md).

## Declared in the criterion, where it is implemented, how to check

| Declared in the criterion | Where it is implemented | How to check | State |
|---|---|---|---|
| CI with at least 3 stages | `checks.yml`: Code style, Build, Tests and coverage, Mutation tests, Libraries; the front end also has End-to-end tests | Open any run in [back end](https://github.com/samitova-ekaterina/ilp-backend/actions) or [front end](https://github.com/samitova-ekaterina/ilp-frontend/actions): the jobs are shown as a graph | Done |
| Code checks: lint and format | Front end: ESLint, Stylelint, Prettier. Back end: the format check with Spotless | The job "Code style" | Front end: done. Back end: the static analysis of the code is being added |
| Build | `./gradlew assemble`; `npm run build` | The job "Build" | Done |
| Testing | Back end: unit tests, integration tests with a real PostgreSQL, coverage threshold 80 %, mutation tests. Front end: component tests with coverage threshold 80 %, end-to-end and accessibility tests in three browser engines, mutation tests | The jobs "Tests and coverage", "End-to-end tests and accessibility", "Mutation tests"; the reports are saved with the run | Done |
| CD, at least one type | Render: the server as a Docker web service, the front end as a static site | `render.yaml` in each repository; the public addresses above | Done |
| Starts on push, on pull request and by hand | `on: push`, `pull_request`, `workflow_dispatch` | The first lines of `checks.yml`; the button "Run workflow" | Done |
| Caching of dependencies | The Gradle cache for every job; the npm cache; the cache of the test browsers | The steps "Restore the libraries downloaded by earlier runs" and "Set up Node.js" | Done |
| Produce artifacts | The reports of tests, coverage, mutation tests, licences and vulnerabilities | The block "Artifacts" on the page of a run | Reports: done. The Docker image and the built front end as artifacts are being added |
| The pipeline fails on build or test errors | Every job stops the run on an error | [A failed run of the front end](https://github.com/samitova-ekaterina/ilp-frontend/actions/runs/47309142705) | Done |
| Clear and readable stage logs | Every job and every step has a name in plain words | The log of any job | Done |
| CI reports show the number of tests and the linter results | In the logs of the jobs and in the saved reports | The saved reports | A summary on the page of a run is being added |
| Cancel the deployment on a failed build | `autoDeployTrigger: checksPass` | `render.yaml` in each repository | Done |
| Check that the server started | `healthCheckPath: /actuator/health/liveness` | `render.yaml` of the back end; [the address itself](https://ilp-backend-7jv7.onrender.com/actuator/health/liveness) | Done |
| Secrets in a protected store | The values are in the closed settings of Render; the file holds only the names | The lines with `sync: false` in `render.yaml` of the back end | Done |
| No secrets in code or YAML | The repositories hold no values; secret scanning and push protection are on | A search in the repositories | Done |
| Static security analysis | Back end: Trivy. Front end: `npm audit`. Licence checks in both | The job "Libraries: licences and vulnerabilities" | Done |
| Pipeline documentation | This document | | The first version |

## The maximum requirements: the state and the plan

| Direction | Item | State |
|---|---|---|
| Advanced CD | Automatic database migration in CD | Done: at the start-up of the application. Moving it to a step of the pipeline is planned |
| Advanced CD | Zero downtime deploy | Planned: a measurement of failed requests during every deployment |
| Advanced CD | Rollback mechanisms | Planned: three ways back, each tried once |
| Advanced CD | Blue/Green deployment | Planned in a small form: a description of how the platform replaces the running version |
| Advanced CD | Canary releases | Not planned: the application runs as one instance on a free plan, so there is no share of the traffic to send to a new version |
| Containerization and Orchestration | Docker multi-stage build | Done |
| Containerization and Orchestration | Docker Compose with multiple services | Planned: the local environment started with one command |
| Containerization and Orchestration | Kubernetes: Deployments, Services, Ingress, automatic deployment through CI | Planned in a small form: the descriptions are checked in a temporary cluster inside every run; the hosting platform stays Render |
| Observability | Grafana, Prometheus | Planned: the application sends its metrics to Grafana Cloud |
| Observability | Elastic Stack | Planned in a small form: a local stand for searching the log of the application |
| Observability | CI/CD logs in a separate storage | Planned |
| Observability | Auto-tagging containers with versions | Planned: the commit and the version number as tags of the image |
| Observability | Slack/Teams/Discord notifications | Planned: Teams |
| Quality Gates | SonarQube or SonarCloud analysis; code smells, bugs, vulnerabilities | Planned: SonarQube Cloud for both repositories |
| Quality Gates | Test coverage > 70 % | Done: the threshold is 80 % in both repositories |
| Quality Gates | Successful pipeline required | Planned: a ruleset for `develop` and `main` |
| Quality Gates | Code review required | The project has one author, so GitHub cannot ask another person for an approval. Every change goes through a pull request and is reviewed before merging; the fixes made after a review are visible in the commit messages |
| Infrastructure as Code | Terraform, Pulumi, Ansible | Not planned: the services are described in `render.yaml`, the infrastructure file of the platform itself, and the project has no machines to configure |
| Infrastructure as Code | Automated environment creation | Planned: the local, the temporary and the staging environments are created from files |
| Infrastructure as Code | Versioned environments | Partly done: `render.yaml`, `Dockerfile`, the pipeline files, the migrations and the versions of the tools are in the repositories. A list of the settings made by hand is being added |

## What is being added

Each step is an issue with sub-issues. All of them are in the milestone CI/CD: [ilp-backend](https://github.com/samitova-ekaterina/ilp-backend/milestone/13) (15 issues, 67 sub-issues) and [ilp-frontend](https://github.com/samitova-ekaterina/ilp-frontend/milestone/13) (9 issues, 25 sub-issues).

| Step | What will appear | Issues |
|---|---|---|
| 1. Order in the repositories | `develop` as the default branch; the Render Blueprints linked to `develop` | [back end #428](https://github.com/samitova-ekaterina/ilp-backend/issues/428), [front end #252](https://github.com/samitova-ekaterina/ilp-frontend/issues/252) |
| 2. Run summary and the final check | The number of tests and the linter results on the page of a run; the build saved as an artifact; one final job | [back end #424](https://github.com/samitova-ekaterina/ilp-backend/issues/424), [front end #256](https://github.com/samitova-ekaterina/ilp-frontend/issues/256) |
| 3. Rule for the branches | Merging into `develop` and `main` only with a green pipeline | [back end #432](https://github.com/samitova-ekaterina/ilp-backend/issues/432), [front end #260](https://github.com/samitova-ekaterina/ilp-frontend/issues/260) |
| 4. Static analysis of the code | SonarQube Cloud for both repositories | [back end #437](https://github.com/samitova-ekaterina/ilp-backend/issues/437), [front end #265](https://github.com/samitova-ekaterina/ilp-frontend/issues/265) |
| 5. Local environment | The whole application started with one command (Docker Compose) | [back end #443](https://github.com/samitova-ekaterina/ilp-backend/issues/443), [front end #271](https://github.com/samitova-ekaterina/ilp-frontend/issues/271) |
| 6. The image is built by the pipeline | The image of the server in a registry, tagged with the commit and the version | [back end #449](https://github.com/samitova-ekaterina/ilp-backend/issues/449) |
| 7. Migrations as a step of the pipeline | The migrations applied before the deployment; the application no longer knows the password of the owner of the database | [back end #455](https://github.com/samitova-ekaterina/ilp-backend/issues/455) |
| 8. Deployment started by the pipeline | Render takes the image that passed the checks | [back end #461](https://github.com/samitova-ekaterina/ilp-backend/issues/461) |
| 9. No downtime and the ways back | The number of failed requests during a deployment; three tried ways back | [back end #467](https://github.com/samitova-ekaterina/ilp-backend/issues/467) |
| 10. Staging environment | A second pair of services and its own database branch; `main` as the branch of releases | [back end #475](https://github.com/samitova-ekaterina/ilp-backend/issues/475), [front end #274](https://github.com/samitova-ekaterina/ilp-frontend/issues/274) |
| 11. Metrics and logs | A dashboard in Grafana Cloud; the logs of the pipeline in a separate storage | [back end #481](https://github.com/samitova-ekaterina/ilp-backend/issues/481), [front end #277](https://github.com/samitova-ekaterina/ilp-frontend/issues/277) |
| 12. Notifications | Messages about the pipeline in Teams | [back end #487](https://github.com/samitova-ekaterina/ilp-backend/issues/487), [front end #280](https://github.com/samitova-ekaterina/ilp-frontend/issues/280) |
| 13. Temporary Kubernetes cluster | The Kubernetes descriptions checked in every run | [back end #490](https://github.com/samitova-ekaterina/ilp-backend/issues/490) |
| 14. Elastic stand | A local stand for searching the log of the application | [back end #496](https://github.com/samitova-ekaterina/ilp-backend/issues/496) |
| 15. Documentation | This document kept up to date; the list of settings made by hand | [back end #501](https://github.com/samitova-ekaterina/ilp-backend/issues/501), [front end #283](https://github.com/samitova-ekaterina/ilp-frontend/issues/283) |
