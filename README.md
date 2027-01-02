# ILP

[![Checks](https://github.com/samitova-ekaterina/ilp-backend/actions/workflows/checks.yml/badge.svg?branch=develop)](https://github.com/samitova-ekaterina/ilp-backend/actions/workflows/checks.yml)

ILP is a web system that turns PDF study materials into interactive exercises and repeats them at growing intervals, adapting to each learner. It is made for private language teachers and for learners from the age of 14, with a teacher or alone.

This is the back-end repository of the project. It contains the server application, written in Java 25 with Spring Boot, and the database: the migrations that create it, its reference and test data, and its documentation.

The project is a diploma project at the European Humanities University, academic year 2026/27. Author: Katsiaryna Samitava.

## What is in the repository

| Path | What it is |
|---|---|
| [`src/main/resources/db/changelog/migrations/`](src/main/resources/db/changelog/migrations/) | 65 Liquibase migrations in plain SQL: structure, reference data, roles, test data, indexes, views, functions, triggers and procedures |
| [`src/main/resources/db/changelog/db.changelog-master.yaml`](src/main/resources/db/changelog/db.changelog-master.yaml) | The order in which the migrations are applied |
| [`docs/database/`](docs/database/) | The documentation of the database; start with its [README](docs/database/README.md) |
| [`docs/database/data-dictionary.md`](docs/database/data-dictionary.md) | The data dictionary: every table and column |
| [`docs/database/schema.md`](docs/database/schema.md) | The logical schema in nine colour-coded blocks |
| [`docs/database/schema.sql`](docs/database/schema.sql) | The whole structure as one SQL script |
| [`tools/database-docs/`](tools/database-docs/README.md) | The program that draws the schema and writes the data dictionary from a database built by the migrations: `./gradlew databaseDocs` |
| `liquibase.properties` | The name of the migration account and the location of the migrations; no address and no password |

## The database at a glance

PostgreSQL 17, two schemas: `core` for operational data and `stats` for anonymous statistics. 68 tables, 132 foreign keys, 128 check constraints, 5 views and a materialized view, 3 triggers, 3 functions and 3 procedures.

## Roles

| Role | For whom | In short |
|---|---|---|
| `ilp_read` | Reports, support, analysis | Reads the data; does not see e-mail addresses, names, password hashes, texts of notes or secret codes, and gets masked views instead |
| `ilp_write` | The application | Reads and changes the working tables; cannot change reference tables or the structure; may only add statistics events |
| `ilp_admin` | Migrations and administration | Everything in both schemas |

The roles are groups of rights without a login. The application connects with its own account, `ilp_app`, which is a member of `ilp_write` and is not a superuser. Details are in [`docs/database/roles-and-access.md`](docs/database/roles-and-access.md).

## How to deploy the database from scratch

The steps assume PostgreSQL 17 and Liquibase 5 are installed. Neither the address of the database nor a password is stored in the repository: Liquibase reads the address from the environment variable `LIQUIBASE_COMMAND_URL` and the password of the migration account from `LIQUIBASE_COMMAND_PASSWORD`.

1. As the PostgreSQL administrator, create the migration account and the database. The account needs the right to create roles, because the roles of the system are created by a migration. The encoding is stated explicitly, so that the database does not inherit whatever the server was installed with:

   ```sql
   CREATE ROLE ilp_owner LOGIN CREATEROLE PASSWORD '...';
   CREATE DATABASE ilp OWNER ilp_owner ENCODING 'UTF8' TEMPLATE template0;
   ```

2. Set `LIQUIBASE_COMMAND_URL` to the JDBC address of the database, in the form `jdbc:postgresql://<host>:<port>/ilp`, and `LIQUIBASE_COMMAND_PASSWORD` to the password of `ilp_owner`. Then run one of the two commands in the root of the repository. Choose before the first run: the second command does not remove test data that is already in the database.

   With the test data:

   ```
   liquibase update
   ```

   On an empty database the expected summary is `Run: 179, Previously run: 0`.

   Without the test data, that is without the changesets marked with the context `test`:

   ```
   liquibase update --context-filter='!test'
   ```

   On an empty database the expected summary is `Run: 171` and `Filtered out: 8`. The single quotes work in Bash and in PowerShell; in double quotes Bash takes `!test` for a command of its history.

3. Create the account of the application outside the repository and give it the writing role only:

   ```sql
   CREATE ROLE ilp_app LOGIN PASSWORD '...';
   GRANT ilp_write TO ilp_app;
   ```

For the local environment described below, the file [`local/database-accounts.sql`](local/database-accounts.sql) creates the same accounts and the same database.

The test users all have the password `TestPassword1`; the database holds only its Argon2id hash. Their addresses are in the reserved domain `example.com`.

## How to start the application on a computer

The file [`docker-compose.yml`](docker-compose.yml) starts the database, the server and the site with one command. Only Git and Docker with Docker Compose are needed, for example Docker Desktop; Java, Node.js and PostgreSQL do not have to be installed: the server is a ready image, and the site is built inside Docker. The commands are run in the root of the repository. Each `docker compose` command names the file, the set, the settings and the profile itself, so a variable of another Compose project in the same window, such as `COMPOSE_FILE`, `COMPOSE_PROJECT_NAME` or `COMPOSE_PROFILES`, does not lead it to another set or to more services. `--profile none` means the usual set: no service has this profile.

1. Once, before the first start or after an update from a version without the site, put the front end next to this repository; Compose builds the site from its folder:

   ```
   git clone https://github.com/samitova-ekaterina/ilp-frontend.git ../ilp-frontend
   ```

   When it lies in another place, `ILP_FRONTEND_FOLDER` in `.env` names it.

2. Only before the first start, copy the sample of the settings and write passwords of your own, of letters and digits, into the new file `.env`. Git ignores this file. The commands leave a file `.env` that is there already as it is: without its passwords the server cannot enter the old database. After an update of the repository compare it with `.env.example` and add the lines that it does not have.

   In Git Bash, Linux and macOS:

   ```
   test -e .env || cp .env.example .env
   ```

   In PowerShell:

   ```
   if (-not (Test-Path .env)) { Copy-Item .env.example .env }
   ```

3. Take the images: PostgreSQL and the server of the newest version of `develop` that runs on Render:

   ```
   docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none pull
   ```

4. Start the set. The first start also builds the site, which takes a few minutes:

   ```
   docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none up -d
   ```

[`http://localhost:8081`](http://localhost:8081) opens the application; until the server is ready, it shows a message to try again in a minute. In about half a minute [`http://localhost:8080/actuator/health`](http://localhost:8080/actuator/health) answers `UP`, and [`http://localhost:8080/swagger-ui.html`](http://localhost:8080/swagger-ui.html) shows the description of the API. At the first start PostgreSQL creates the accounts and the database from [`local/database-accounts.sql`](local/database-accounts.sql), and the server applies the migrations.

| To do | Command |
|---|---|
| Start the set again, with the data and the settings as they were | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none up -d` |
| Read the log of the server | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none logs server` |
| Start the database and the server without the site, for work on the front end with `npm run dev`; the folder of the front end is not needed | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none up -d database server` |
| Build the site again after its code has changed, also after `git pull` in the folder of the front end; `up -d` alone starts the site that was built before | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none up -d --build` |
| Start the set together with the search in the log | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile log-search up -d` |
| Stop the set together with the search in the log, and keep the data | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile log-search down` |
| Stop the set together with the search in the log, and erase all data: the three volumes named below and the two of the search | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile log-search down --volumes` |
| Stop the set and keep the data | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none down` |
| See the volumes of the set | `docker volume ls --filter label=com.docker.compose.project=ilp` |
| Stop the set and erase the database, the uploaded files and the log of the server: the volumes `ilp_database`, `ilp_files` and `ilp_logs`, nothing else | `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none down --volumes` |
| Run the server built from the code of this folder; the build needs a JDK 25 | `./gradlew bootJar`, then `docker build --tag ilp-backend:mine .`, then `ILP_SERVER_IMAGE=ilp-backend:mine` in `.env` and `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none up -d` |

- **Examples.** The set starts without users. With `ILP_LIQUIBASE_CONTEXTS=test` in `.env` the first start also adds the invented users, materials and lessons of the test data. This is chosen before the first start: the examples cannot be added to a database that was created without them, the server then stops with an error, and they are removed only together with all the data.
- **Data.** The database lies in the volume `ilp_database`, the uploaded files in the volume `ilp_files` and the log of the server in the volume `ilp_logs`; all three stay when the containers are removed or replaced.
- **Passwords.** They are set at the first start. After a change of `LIQUIBASE_COMMAND_PASSWORD` or `ILP_APP_PASSWORD` in `.env` the server cannot enter the old database and stops, and a new `ILP_DB_ADMIN_PASSWORD` has no effect on it, so the data is erased first.
- **An interrupted first start.** When the first start was broken off before the accounts were created, Compose says that the database is unhealthy. Erase the data and start again.
- **Settings of the computer.** A variable with the same name that is set in the system, for example `ILP_APP_PASSWORD`, is used instead of the line in `.env`.
- **Ports.** The server and the site answer only on this computer. When the port 8080 or 8081 is taken, `ILP_SERVER_PORT` or `ILP_SITE_PORT` in `.env` names another one; before the next start run `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none down`, otherwise Docker may start the container without its network. The database has no port outside the set; `docker compose --file docker-compose.yml --project-name ilp --env-file .env --profile none exec database psql -U postgres -d ilp` opens it.
- **Letters** are not sent: the set has no key of the mail service. Instead of a letter the server writes a warning to its log.
- **The search in the log.** With `--profile log-search` Elasticsearch, Kibana and Filebeat start too; together they may take up to 3.3 GB of memory. The first start also downloads their images; after that the command ends when Kibana answers, in a minute or two. Kibana opens at [`http://localhost:5601`](http://localhost:5601), only on this computer and without a sign-in: it holds nothing but the log of the server. Its saved search [`A request by its number`](http://localhost:5601/app/discover#/view/request-by-number) shows what the server wrote about its requests, and with a number in place of the star, about one of them. When the port is taken, `ILP_KIBANA_PORT` in `.env` names another one, and both addresses change with it. Once the search has been started, stop the set and erase its data with `--profile log-search` too: without it the containers of the search stay, and `ilp_logs` is not erased while they hold it, even stopped. What the search has gathered lies in two volumes of its own, `ilp_log-search` and `ilp_log-position`. How to find a request by its number, see [the search in the log](docs/pipeline.md#the-search-in-the-log-of-the-server).
- **An older image of the server.** The server writes its log also into the volume `ilp_logs`. With an image made before this volume was added the server works, but it cannot write there, and the search finds nothing: take the images anew with step 3, or build an image of your own again as the last row of the table says, and then start the set. Step 3 takes the version that runs on Render: after [a return](docs/pipeline.md#the-return-to-an-earlier-version) to `v0.1.0` it takes such an old image too; then name another one in `ILP_SERVER_IMAGE`: the image of a later commit in the registry, `ghcr.io/samitova-ekaterina/ilp-backend:<the commit, all 40 characters>`, or one of your own.
- **The site** and the API have one address: requests that start with `/api/` go on to the server. The pages open also while the server is still starting. How the image is made, see [its repository](https://github.com/samitova-ekaterina/ilp-frontend#the-image-of-the-site).
- **The site cannot be built**, for example because its folder is missing. Compose then stops before it starts anything. For a missing folder the message can, depending on the version of Compose, speak of `additional privileges requested`. The table above has the command that starts the database and the server without the site.

In every run that checks the code the pipeline starts the database and the server of this set and asks one request, see [the pipeline](docs/pipeline.md).

## How the application is deployed

The application runs on Render and uses a PostgreSQL 17 database on Neon; both are in the region Frankfurt. The plan of Render is `1c-2g`, one processor and 2 GB of memory: on 01.01.2027 the application ran out of the 512 MB of the free plan at its start. Neon is on its free plan. Files are kept in a storage with the S3 interface, because the disk of a service on Render, unless a persistent one is attached, is emptied at every deployment and restart. The storage is named by settings, so another service with the same interface takes its place without a change of the code.

The public address is `https://ilp-backend-7jv7.onrender.com`. It has no start page; these addresses answer:

| Address | What it shows |
|---|---|
| [`/actuator/health`](https://ilp-backend-7jv7.onrender.com/actuator/health) | The state of the application |
| [`/swagger-ui.html`](https://ilp-backend-7jv7.onrender.com/swagger-ui.html) | The description of the API |
| [`/api/v1/languages`](https://ilp-backend-7jv7.onrender.com/api/v1/languages) | The first request of the API: the list of languages |

- [`Dockerfile`](Dockerfile) builds the image from the application file in `build/libs`, so on a computer `./gradlew bootJar` comes first: the first stage splits the file into the layers of Spring Boot, the second holds only Java 25 and those layers and runs as an ordinary user.
- [`render.yaml`](render.yaml) describes the service for Render: the image it runs, the plan, the region, the health check and the names of the settings.
- Render builds nothing: after a push to `develop` with all checks green, the pipeline publishes the image to the GitHub registry, asks Render to run it by its checksum and waits until the new version answers. The deploy address is a secret of the GitHub environment `deployed`, which only `develop` may use. See [the pipeline](docs/pipeline.md).

The service reads its values from the closed settings of the platform; none of them is in the repository. The two limits of an upload have values of their own and are set only to change them:

| Setting | What it holds |
|---|---|
| `ILP_DB_URL` | The JDBC address of the database |
| `ILP_APP_PASSWORD` | The password of `ilp_app`, the account the application works under |
| `LIQUIBASE_COMMAND_PASSWORD` | The password of `ilp_owner`, the account that applies the migrations at start-up |
| `ILP_MAIL_API_KEY` | The key of Brevo, the mail service the application sends letters through. While it is not set, letters are not sent and a warning is written to the log |
| `ILP_MAIL_SENDER_ADDRESS` | The address letters are sent from |
| `ILP_SCREEN_ADDRESS` | The address the front end is opened at: the links in the letters lead there. It is not a secret, but it differs from one environment to another. While it is not set, letters with a link are not sent and a warning is written to the log |
| `ILP_STORAGE_KIND` | Where uploaded files lie: `s3` on the platform. While it is not set, the value is `disk`: the files lie in a folder on the disk of the service and are lost when it restarts. The log says at every start which of the two works |
| `ILP_STORAGE_ENDPOINT` | The address of the file storage, with `https://` |
| `ILP_STORAGE_REGION` | The region of the file storage, as its service names it |
| `ILP_STORAGE_BUCKET` | The name of the bucket the files lie in |
| `ILP_STORAGE_ACCESS_KEY` | The identifier of the key of the file storage |
| `ILP_STORAGE_SECRET_KEY` | The secret part of the same key |
| `ILP_UPLOAD_MAX_FILE_SIZE` | The largest size of an uploaded PDF, such as `20MB`. While it is not set, the size is 50 MB |
| `ILP_UPLOAD_MAX_PAGES` | The largest number of pages of an uploaded PDF. While it is not set, the number is 30 |
| `ILP_MATERIALS_POLL_AFTER_SECONDS` | After how many seconds the front end asks again about a material that is still processed; the server sends the number in the header `Retry-After`. While it is not set, the number is 1 |
| `ILP_METRICS_ENABLED` | `true` on the platform: the application sends its metrics to Grafana Cloud. While it is not set, nothing is sent |
| `ILP_METRICS_URL` | The address that takes the metrics, with `/v1/metrics` at the end |
| `ILP_METRICS_AUTHORIZATION` | The header with the key of the metrics: the word `Basic` and the user number with the key in Base64 |

With the kind `s3` the application does not start while one of the other five values is empty, and the error names every empty one. On the computer of a developer none of the six is needed. When the application is started with Java, files lie in the folder `ilp-files` among the temporary files, and `ILP_STORAGE_FOLDER` names another folder. When it is started with Docker Compose, files lie in the volume `files`, in the folder `/home/ilp/files` of the container.

On this plan the server does not stop without requests. The database does: Neon puts it to sleep after five minutes without queries, and the next query wakes it. Its free plan gives 100 hours of a whole compute unit a month, and the smallest database, a quarter of a unit, would use them up in about 17 days without sleep. So the application closes the connections that nobody uses (`spring.datasource.hikari` in [`application.yaml`](src/main/resources/application.yaml)), and only the hourly clean-up of sessions and failed sign-ins wakes the database when nobody works with the application.

The first measurement under a small load is described in [`docs/load-testing.md`](docs/load-testing.md).

### Preparing an empty database for the application

At start-up the application applies the migrations as `ilp_owner` and then connects as `ilp_app`. So, unlike the manual way above, the account of the application must exist before the first start:

1. Create `ilp_owner` with the right to create roles, and the database `ilp` owned by it. On Neon both are created in the Neon Console: a role created there has the right to create roles.
2. As `ilp_owner`, create the group role and the account of the application:

   ```sql
   CREATE ROLE ilp_write NOLOGIN;
   CREATE ROLE ilp_app LOGIN PASSWORD '...';
   GRANT ilp_write TO ilp_app;
   ```

   The migration that creates the roles skips a role that already exists.
3. Start the application: it applies the migrations without the test data and begins to serve requests.

## How to run the tests

`./gradlew check` runs the check of the code format, the fast tests, the integration tests, the coverage check and the check of the licences of the libraries. The integration tests start PostgreSQL and a stand-in for the file storage in containers, so Docker has to be running.

- The coverage report is written to `build/reports/jacoco/test/html/index.html`. The build fails when less than 80 % of the lines are covered.
- On GitHub the same checks run on every push to a pull request and to `develop` that changes more than `.md` files, and the reports of a run are attached to it as files: [Checks](https://github.com/samitova-ekaterina/ilp-backend/actions/workflows/checks.yml?query=branch%3Adevelop).
- The rules of the tests, the other commands and the mutation tests are described in [`docs/testing-conventions.md`](docs/testing-conventions.md).

### What the tests do not cover

| What | Why |
|---|---|
| The real mail service Brevo | No test sends a letter: the integration tests put `RecordingMailService` in its place, and `BrevoMailServiceTest` answers the requests of the client with `MockRestServiceServer` |
| The real service Have I Been Pwned | The integration tests use a stand-in to which no password is known, and `HibpLeakedPasswordServiceTest` starts WireMock in its place |
| The real file storage | The integration tests run against S3Mock and the fast tests against WireMock. Neither checks the signature of a request or the keys, and a storage of another company may differ from both. The same set of tests is run by hand against the real storage: `./gradlew storageTrial`, see [the trial](docs/testing-conventions.md#the-trial-of-the-file-storage) |
| Whether the key of the file storage may write | The general health address asks only whether the bucket answers to the key, so it answers `UP` with a key that may not write. The trial shows that a key may store and delete, but only the key it was run with |
| The limits for connecting to Brevo and to Have I Been Pwned | `BrevoConfigTest` and `HibpLeakedPasswordServiceTest` check only the limit for waiting for an answer. A server that keeps silent when a connection is opened cannot be imitated reliably: such an address may as well refuse at once |
| The real Grafana Cloud | `MetricLabelsIT` checks the names and the labels inside the application, and the tests of the alert rules use series written by hand; the scripts that send the logs of the pipeline run with a fake `curl`. Whether the series arrive under the names used in [`monitoring`](monitoring), whether the dashboard and the rules load, whether a letter comes and whether the logs are whole is looked at by hand after the first sending and after a change of these files |
| The server on Render | The tests do not run against it. After a deploy the pipeline only waits until the new version names its commit at `/actuator/info` and answers `UP` at `/actuator/health/readiness`, and Render checks `/actuator/health/liveness`; the load is measured separately, see [`docs/load-testing.md`](docs/load-testing.md) |
| The states of parsing as the application writes them | No code starts a run of parsing or saves an exercise yet. The tests of reading and listing materials, of the check of parsing, of what the author confirms, corrects and approves and of the next task of a learner write the statuses, the runs, the exercises and the flags into the database themselves, with `LibraryData`; the branch that adds the parsing service checks the two together |
| Changes that only an integration test would notice | The mutation tests run the fast tests only, so the report counts such a change as not noticed |
| One change of the mutation tests in `TeacherGroups.java` | For an empty code of a language the method `languageOf` gives `0` instead of `null`. The empty code is already among the mistakes of the form, and the group is refused before the value is read, so no test can tell them apart |
| Two changes of the queries of the library in `MaterialRepository.java` | Without `NULLS LAST` the order of the list and of the numbers by the level is the same: PostgreSQL puts the rows without a level last by itself when the order goes up. Counting the places to check by one join instead of the sum of two counts gives the same numbers and only takes longer, on every row of a page; a comment in `FlagRepository.java` says why the two counts stay |
| The mark `readOnly` of the transactions that only read | Without it every answer stays the same: the mark makes the database refuse a write, and these methods write nothing. Tests hold the isolation level of the answers with several reads and that one report is read in one transaction. |
| The diagrams of the schema and the data dictionary | No test fails when they fall behind the migrations, and the program in `tools/database-docs` has no tests of its own. After a migration that changes the structure, `./gradlew databaseDocs` builds them anew and Git shows what changed, see [After a migration](tools/database-docs/README.md#after-a-migration) |
| The full list of refusals of an address | A test checks only that every address has `@Refuses` and names no common refusal in it. Whether the list holds every refusal that the code of the address can give is checked by reading the code, in the review before a pull request |
| What a text of the API description says | A test counts the limits and checks the words of every text, but not its meaning. The meaning is checked by reading, in the review before a pull request |
| A name that a font draws empty | The rule of names refuses spaces of any kind and invisible characters. Letters and symbols that a font draws empty, such as the Hangul filler, still pass. A teacher can remove such a member from the group |

## Where the Back-end criterion is implemented

The rows follow the requirements of the Back-end rubric of the course. "Planned" means that the work is in the plan of the project and is not written yet.

### Minimum requirements

| Requirement | Where to look | State |
|---|---|---|
| Modern framework | Spring Boot 4 on Java 25: [`build.gradle`](build.gradle) | Done |
| Data state management | PostgreSQL 17. The structure is created only by the migrations in [`src/main/resources/db/changelog/migrations/`](src/main/resources/db/changelog/migrations/); the documentation is in [`docs/database/`](docs/database/) | Done |
| ORM | Hibernate through Spring Data JPA: the table classes are in the `model` package of each module, with the rows that a query reads from several tables, the repositories in `repository`. At start-up Hibernate only compares the classes with the database (`ddl-auto: validate`) | Done |
| Application architecture | The modules `reference`, `users`, `mail`, `groups`, `storage`, `materials` and `practice` and the shared `common` in [`src/main/java/io/github/samitovaekaterina/ilp/`](src/main/java/io/github/samitovaekaterina/ilp/); inside a module the layers `web`, `service`, `repository` and `model`. [`ArchitectureTest`](src/test/java/io/github/samitovaekaterina/ilp/ArchitectureTest.java) fails the build when a layer or a module breaks its rule. It also fails when an account is changed outside `Accounts`, or a learning link or a membership outside `LearningLinks`. A flag is changed only by `PlaceConfirmation` and `AnswerCorrection`, and a task only by `AnswerCorrection`. An exercise is changed only by `ExerciseExclusion` and `MaterialApproval`. The same test fails when these classes change a row without locking it, and when any class takes the present moment past the common clock. In `materials` and `practice` it fails on a public setter of a table class and on a repository method that deletes or hides its query. The tests with the database check which row is locked | Done |
| Design principles (SOLID) | A class has one task, for example [`PauseRule`](src/main/java/io/github/samitovaekaterina/ilp/users/service/PauseRule.java), [`ComingOfAge`](src/main/java/io/github/samitovaekaterina/ilp/users/service/ComingOfAge.java), [`AttemptCounter`](src/main/java/io/github/samitovaekaterina/ilp/users/service/AttemptCounter.java), [`OneTimeLinks`](src/main/java/io/github/samitovaekaterina/ilp/users/service/OneTimeLinks.java) and [`CurrentPassword`](src/main/java/io/github/samitovaekaterina/ilp/users/service/CurrentPassword.java). Where an outside service stands behind the code, the code depends on an interface: [`MailService`](src/main/java/io/github/samitovaekaterina/ilp/mail/service/MailService.java), [`MailQueue`](src/main/java/io/github/samitovaekaterina/ilp/mail/service/MailQueue.java), [`LeakedPasswordService`](src/main/java/io/github/samitovaekaterina/ilp/users/service/LeakedPasswordService.java), [`FileStorage`](src/main/java/io/github/samitovaekaterina/ilp/storage/service/FileStorage.java). [`PdfReader`](src/main/java/io/github/samitovaekaterina/ilp/materials/pdf/PdfReader.java) stands in the same way before the library that reads PDF. `FileStorage` has two implementations, a folder on disk and a storage with the S3 interface; a setting chooses between them, and both pass the same set of tests. Dependencies are passed through constructors | Done |
| API description | Generated from the code as OpenAPI: [Swagger UI of the deployed application](https://ilp-backend-7jv7.onrender.com/swagger-ui.html). Every address has a summary and a description, the addresses stand in readable groups, and the fields that need it are described. A saved copy, [`docs/api/openapi.json`](docs/api/openapi.json), is kept equal to the code by the test `ApiDescriptionIT`, which also fails on an address without a summary, a description or a group of its own, and on a text against the rules of [Descriptions](docs/api-conventions.md#descriptions). The rules of the API are in [`docs/api-conventions.md`](docs/api-conventions.md) | Done |
| Global error handling | [`GlobalExceptionHandler`](src/main/java/io/github/samitovaekaterina/ilp/common/web/GlobalExceptionHandler.java): every error is answered in one format (RFC 9457) with a permanent name from [`ErrorCode`](src/main/java/io/github/samitovaekaterina/ilp/common/error/ErrorCode.java). The refusals of Spring Security reach the same handler through [`RefusalHandler`](src/main/java/io/github/samitovaekaterina/ilp/common/security/RefusalHandler.java) | Done |
| Logging | On the platform every line is JSON in the ECS layout: the profile `json-logs` in [`application.yaml`](src/main/resources/application.yaml), switched on in [`render.yaml`](render.yaml). Every request gets a number that stands in each log line, in the `X-Request-Id` header and in the error body: [`RequestIdFilter`](src/main/java/io/github/samitovaekaterina/ilp/common/web/RequestIdFilter.java). Events and refusals of registration, sign-in and the changes of an account (the address, the password, the switches "I teach" and "I learn") are written by [`EventLog`](src/main/java/io/github/samitovaekaterina/ilp/common/log/EventLog.java). The events of groups, learning and uploads are written the same way; the list is in [Security](#security) | Done |
| Production deployment | Render and Neon: [How the application is deployed](#how-the-application-is-deployed). The general health address counts the database and the file storage; the readiness does not count the storage, so its failure stops neither a deployment nor the rest of the application | Done |
| Test coverage | Unit, property-based, integration and architecture tests in [`src/test/`](src/test/); the threshold of 80 % of lines is checked on every push to a pull request and to `develop` that changes more than `.md` files: [How to run the tests](#how-to-run-the-tests) | Done |

### General constraints

| Requirement | Where to look | State |
|---|---|---|
| No paid libraries | [`docs/library-checks.md`](docs/library-checks.md): the licences of all libraries are compared with an allowed list on every push to a pull request and to `develop` that changes more than `.md` files | Done |
| No vulnerable packages | The same document: Trivy scans the libraries packed into the application file, and a critical vulnerability fails the run | Done |
| Version control | Git. Every piece of work is a branch and a pull request into `develop`: [pull requests](https://github.com/samitova-ekaterina/ilp-backend/pulls?q=is%3Apr), [issues](https://github.com/samitova-ekaterina/ilp-backend/issues), [milestones](https://github.com/samitova-ekaterina/ilp-backend/milestones) | Done |
| JSON | Requests, responses and errors are JSON; only a request with a file is a form: [`docs/api-conventions.md`](docs/api-conventions.md#data) | Done |
| Storing secrets | The repository holds no password, key or token. The application reads them from the environment variables listed in [How the application is deployed](#how-the-application-is-deployed). The pipeline keeps its keys in GitHub Secrets: the key of SonarQube Cloud, the deploy address of Render in the environment `deployed`, and the key of the storage of the logs and the address of the messages in Teams in the environment `logs`, see [the pipeline](docs/pipeline.md#secrets-and-security) | Done |
| Automatic deployment from the repository | After a push to `develop` with all checks green, the pipeline builds the image from the [`Dockerfile`](Dockerfile), publishes it and asks Render to run it, then waits until the new version answers. The application applies the migrations at start-up | Done |
| No own encryption protocols | Passwords: Argon2id of Spring Security, [`PasswordEncoderConfig`](src/main/java/io/github/samitovaekaterina/ilp/common/security/PasswordEncoderConfig.java). Sessions: Spring Session, kept in the database. Anti-forgery token: Spring Security. See [Security](#security) | Done |
| No outdated or educational-only libraries | Current releases of Spring Boot, Hibernate, Liquibase and the PostgreSQL driver: [`build.gradle`](build.gradle) | Done |
| No stubs instead of a real API | Every address of the API works with the database; the integration tests run against a real PostgreSQL in a container | Done |
| Modularity | See "Application architecture" above | Done |

### Maximum requirements

| Requirement | Where to look | State |
|---|---|---|
| CI/CD practices | Now: the workflow [`checks.yml`](.github/workflows/checks.yml) runs on every push to a pull request and after every merge into `develop`; a change of only `.md` files skips the checks of the code. Every other run builds the image when the jobs before it have passed; after a push to `develop` with all checks green, it pushes the image to the GitHub registry, tagged with the commit, asks Render to run the image of the newest commit of `develop` that has one, waits until the new version answers and only then moves the tag `develop` to it. The secrets of the application come from the closed settings of the platform; the deploy address is a secret of the GitHub environment `deployed`. See [`docs/pipeline.md`](docs/pipeline.md) | Done |
| Microservice architecture | The system is one application split into modules with checked borders | Not planned |
| Asynchronous communication | No message queue: there is one application | Not planned |
| Caching | A cache of the reference lists: [the task](https://github.com/samitova-ekaterina/ilp-backend/issues/420) | Planned |
| System monitoring | Now: the state of the application at [`/actuator/health`](https://ilp-backend-7jv7.onrender.com/actuator/health). The application sends its metrics to Grafana Cloud once a minute; the dashboard with the requests, the errors, the time of an answer, the memory and the database connections is the file [`monitoring/dashboard.json`](monitoring/dashboard.json), see [Observability](docs/pipeline.md#observability) | Done |
| Log management system | Structured logs with the number of the request. On a computer Elasticsearch and Kibana search the log by this number, see [the search in the log](docs/pipeline.md#the-search-in-the-log-of-the-server); on Render the log is read as a list | Done for a computer |
| Request tracing | The number of a request follows it through the whole application: every log line, the response header and the error body. There is one application, so a request does not pass between services | Done for one application |
| Alerting | Two alerts on the metrics of the server, many errors and slow answers, send a letter: [`monitoring/alert-rules.yaml`](monitoring/alert-rules.yaml), see [the alerts](docs/pipeline.md#the-dashboard-and-the-alerts). Red runs of the workflow Checks in the branches of this repository and each of its runs in `develop` and `main`, with the outcome of the deployment, are written to Teams, see [the messages](docs/pipeline.md#the-messages-in-teams) | Done |
| Quality gates | Code format, static analysis with SonarQube Cloud, tests, coverage of at least 80 %, mutation tests with a threshold of 80 %, licences and vulnerabilities, the build of the container image and the tests of the scripts that publish and deploy it. Merging into `develop` or `main` requires a successful `All checks` job. For pull requests from this repository into `develop`, that job also requires the SonarQube Cloud quality gate to pass and no new issues in the analysis. When a pull request changes only `.md` files, these checks are skipped, and `All checks` passes when the first job has passed: it reads the changed files and compares what this file says about the local environment with a checked text. The pipeline deploys a new version only when all checks of the commit have passed. See [the pipeline](docs/pipeline.md) | Done |

## Security

The repository contains no password, key or token: they are read from environment variables, and `.gitignore` excludes local settings files. Passwords of users are stored only as Argon2id hashes; the parameters of the hash are the named settings `ilp.security.password-hash.*` in [`application.yaml`](src/main/resources/application.yaml).

Every address of the application is closed to a visitor who is not signed in, except a short list of open ones kept in one class. A session is kept in the database and ends 30 days after it was created, however recently it was used; the period is the setting `ilp.security.session-lifetime`. Every sign-in begins a new session, also when the request came with an earlier one: the earlier session is closed, and the 30 days are counted from the sign-in. A session also ends when the account no longer has the password or the e-mail address the user was let in by. A session keeps a mark of both, and every request of a signed-in user is compared with the account: a sign-in that was still being checked while the password or the address was replaced begins no working session, and a session whose roles have fallen behind gets the roles of the account. The cookie of the session is not readable by scripts and is sent only over HTTPS and only with requests from the site itself. Every changing request carries an anti-forgery token. The rules and the answers of a refusal are described in [`docs/api-conventions.md`](docs/api-conventions.md#sign-in-and-access).

A user registers with an e-mail address and a password of 15 to 128 characters. A new password is refused when it is known from leaks: first by a list kept in the project as hashes, then by the service Have I Been Pwned, which receives only the first five characters of a hash of the password. The address of the service and its time limits are the settings `ilp.security.leaked-passwords.*`; when the service does not answer in time, the list in the project remains the check.

Sign-in gives one answer to a wrong address and to a wrong password. After the third failed attempt in a row for one address further attempts are refused for a minute, and every next failure doubles the pause, up to 15 minutes. The count is kept in the database, so it holds after a restart, and starts anew 24 hours after the last failure; the period is the setting `ilp.security.failed-attempts.forget-after`. Registrations with an address that already has an account are counted the same way, and the owner of the address gets a letter about the attempt. An attempt is counted before its password is looked at, also one with a password longer than any accepted, so during a pause every sign-in for the address gets the same answer whatever the length of the password.

After a registration the user gets a letter with a link that confirms the e-mail address and works with the application at once, without waiting for the letter. The link works once and for 24 hours; a newer letter replaces the earlier links, and the database keeps only a hash of the value in a link. While the address is not confirmed, the user can correct a mistyped one in the settings; a confirmed address is not changed there. A confirmed address gets no more confirmation letters, also when the request for one came a moment before the confirmation, and the moment of the confirmation stays the first one. A registration or a correction whose new address is confirmed before its own letter is written ends as a success without that letter.

A forgotten password is replaced through a letter with a link that works once and for an hour. The request for the letter is answered the same way for any address, and the letter goes only to a confirmed address of an account: until an address is confirmed, the password is not changed by mail. A new password passes the same rules as at registration. After it is set, every session of the user ends, and the owner gets a letter that the password was changed. A request for the letter made while the application stops is answered the same way; the letter is not written, the log says so, and the user asks again. The times of both links are the settings `ilp.links.*`; the letters name these times in words.

In the settings a change of the password and a correction of the address ask for the current password. After such a change the other sessions of the user end and the session of the request goes on. Every change in the settings, from the name to the answer about statistics, is saved only while the account still has the password and the address the session was let in by. When either has just been changed on another device or by a letter, the request is answered as from a session that has ended and changes nothing: a new password is never written over. A letter with a link goes to the address the account has at the moment the link is made. An adult learner can switch on "I teach" and gets the role of a teacher on every device without signing in again. The switch "I learn" and joining a group give the role of a learner the same way. The consent to statistics is given and withdrawn in the settings. Requests for letters and wrong current passwords are counted for an address with the same pauses as failed sign-ins.

A teacher invites learners to a group by a code: 8 characters of 31 kinds from a cryptographically strong source. A new group gets an invitation at once, and a group has at most one working invitation. A new invitation revokes the earlier one, and the teacher can revoke the current one without a new one. An invitation works for 14 days from its creation; the period is the setting `ilp.groups.invitation-lifetime`. The code is stored in plain form, not as a hash, because the teacher gets it again with the group. The reading role of the database does not see it. The code never stands in an address: requests carry it in their body, and an invitation link after `#`. Every code a user sends is counted for the account, with the same pauses as failed sign-ins. Only a new membership clears the count. A teacher sees the learners of a group by name, never by e-mail address. A learner sees the name of the group, its language and the name of the teacher, not the other learners. The addresses of groups, the refusals and why codes have no limit by network address are in [`docs/api-conventions.md`](docs/api-conventions.md#sign-in-and-access).

A material is uploaded only by a signed-in user: for students by one who teaches, for oneself by one who learns. The server knows a PDF by its content, not by its name or by the type the browser sends. It refuses a file that is too large, damaged, too complex to read, protected by a password or a certificate, without text, or whose owner forbids taking the text. The limits of the size and of the number of pages are the settings `ilp.materials.upload.*`. The file is checked in a folder of the application alone and is stored under a random key, so its name never becomes a path. The user must confirm the right to upload the file, and the moment of the confirmation is kept with the material. The refusals are in [`docs/api-conventions.md`](docs/api-conventions.md#errors).

Registration, sign-in and their refusals, the confirmation and the correction of the address, a change of the password, the switch "I teach", a wrong current password in the settings, the end of a session whose password or address was replaced and a change in the settings refused for the same reason are written to the log with the number of the user and never with the address, the name, the password or the value from a letter. Events of groups and learning are written the same way: the creation of a group, a new membership in a group, the start of learning, a request refused during a pause after too many invitation codes and an attempt to open a group of another teacher. An upload of a material, every refusal of one with its reason and the opening of an own course are events too. The refusals include those the server gives before the upload begins, such as a file over the limit. A request without a session or without the anti-forgery token is refused before it counts as an upload, and the log has only the line of the request. The name of the file and its text never reach the log, nor does the code of an invitation. An attempt to read a material of another user, the report of its parsing, its flagged places or its exercises is written as the refusal `material-access`, with the number of the user and without the short value of the material. A stored file that could not be deleted after a failure is written with its key as `orphan-file`, to be deleted by hand. When the answer of the database to the saving was lost, the key is written as `possible-orphan-file`: the material may be there, so the file is deleted only when no material names it. The text of a database error names the broken rule only: the database driver is set not to add the stored values to it, so an address cannot reach the log this way either.

## Status and plan

The project is in active development on the `develop` branch.

- Implemented now: the server skeleton; registration, sign-in, sign-out and the request "who am I", with sessions kept in the database, a pause after failed attempts and a check of new passwords against leaked ones; the confirmation of the e-mail address and a new password by a letter; the settings of an account: the name, the language and the time zone, the password, the correction of the address, the switches "I teach" and "I learn" and the consent to statistics; groups of a teacher with an invitation by a code, joining a group by the code, leaving a group and removing a learner from it, the learning links of a learner; the storage of files, in a folder or in a storage with the S3 interface; the upload of a PDF as a material, for students or for oneself, with the lists of levels and languages and the limits it needs; the reading of an own material with the state of its parsing, the list of the own materials page by page and their numbers by the level, the report of the parsing of a material, its flagged places and its exercises; the core of the parsing, which turns the text of a PDF into exercises with their items, options, word banks and answers and which the application does not call yet; the next task of a learner who learns alone, without the check of the answer; unit and integration tests of the server, mutation tests, a coverage threshold of 80 % checked on every push that changes more than `.md` files, all checks run in GitHub Actions.
- Planned: the service that parses an uploaded PDF and saves its exercises, the types of exercises and their flags, and the revision calculation, with tests for each part. UI and end-to-end tests live in [ilp-frontend](https://github.com/samitova-ekaterina/ilp-frontend/tree/develop).
- Each planned piece of work is an issue with sub-issues: [milestones](https://github.com/samitova-ekaterina/ilp-backend/milestones), [issues](https://github.com/samitova-ekaterina/ilp-backend/issues).
