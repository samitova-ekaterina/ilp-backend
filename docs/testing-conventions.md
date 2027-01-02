# Testing conventions

These rules apply to the tests of both projects, `ilp-backend` and `ilp-frontend`. A new test follows them from its first line; this is checked in code review.

## Back end

Tests live in `src/test/java`, in the same package as the class they test. The name of the test class tells what kind of test it is:

| Name | Kind | May use |
|---|---|---|
| `...Test` | Fast test | Only the code under test and test doubles: no database, no network, no files outside the test |
| `...IT` | Integration test | The assembled application and a real PostgreSQL, or a stand-in for an outside service in a container |
| `...Trial` | Trial, run only by hand | A real outside service |

A fast test that checks a property on generated values instead of single examples is named `...PropertyTest`. A new one is a plain JUnit test with its own generator on a fixed seed: when it fails, it prints the seed, the number of the case and the generated value, so the case is repeated. The older ones are written with jqwik, where a failing property prints the smallest value that breaks it; issue #588 moves them to the same form.

An integration test extends `IntegrationTestBase`. The base class starts one PostgreSQL 17.5 in a Docker container for the whole run, creates the database accounts in it with passwords generated for this run, and starts the application against it. The test of the migrations, `MigrationsIT`, starts its own empty database. `S3FileStorageIT` needs neither the application nor the database and starts only S3Mock.

A test that sends a changing request (`POST`, `PUT`, `PATCH` or `DELETE`) adds the anti-forgery token with `AntiForgery.token()`, the way the front end does; without the token the server answers 403 before the request reaches the code under test.

The properties of the session cookie are checked by a test with a started server, as in `SessionCookieIT`: without a started server the settings from `application.yaml` do not reach the cookie.

An integration test registers and signs in its users through the API with `TestUsers`, as the screen does. Each test class gives its own domain of e-mail addresses. After a test, `removeAll()` removes the users of that domain with everything of theirs, and all sessions.

A test that needs a language besides the ones of the migrations, or a second language of materials, takes `AddedLanguages`. It adds a language, gives one its recognition words, and after the test removes only what it has added.

A test that needs a material in a state no request can bring about yet, such as one with a failed run of parsing or with approved exercises, writes it with `LibraryData`, past the application. Its rows go away with the user who owns them, and it stores no file.

A test that checks that a request waits for a row locked by another uses `TestLocks`. The first request stops in the middle of its operation and holds the rows it has locked. That another request waits is told by the database: `waitUntilWaiting` counts the locks asked for and not got in `pg_locks`. Such a test never waits a fixed time; `TestLocks.AT_MOST` only ends a test that has gone wrong.

The event log is checked through the API, as the running server writes it. `EventsInTheLogIT`, `AccountChangesInTheLogIT`, `GroupEventsInTheLogIT` and `MaterialEventsInTheLogIT` make the steps as the screen does and read the captured output. Together they check that no address, password, name, value from a letter or code reaches the log, nor the name or the text of an uploaded file.

## Front end

- A component test is named `Name.test.tsx` and lies next to the component `Name.tsx`.
- End-to-end tests lie in the folder `e2e` at the root of the project.

## Names and structure

- The name of a test is a plain phrase that says what must happen: `unexpectedFailureReturns500WithoutInternalDetails`, not `testHandler2`.
- A test has three parts in this order: preparation, action, check. One test checks one behaviour.
- A test checks behaviour, not implementation: it looks at the response, the stored data or the log line, not at how the code produces them.
- Tests do not depend on each other or on the order in which they run. A test that fails and then passes without a change in the code is treated as a defect and is fixed, not rerun.

## Outside services in tests

No test that runs with `./gradlew check` or in the pipeline sends a request to an outside service: a test gives the same result without a network, and a run of the tests sends no letter and no hash of a password anywhere.

| Outside service | In an integration test | In the fast test of its client |
|---|---|---|
| The mail service Brevo | `IntegrationTestBase` puts `RecordingMailService` in the place of the mail service; it keeps the letters in memory. A test takes it with `@Autowired`, empties it before each test with `forgetLetters()` and reads what was "sent" with `letters()` | `BrevoMailServiceTest` binds `MockRestServiceServer` to the HTTP client: the test states the request it expects and the answer Brevo would give, and no request leaves the test |
| The leaked-password service Have I Been Pwned | `IntegrationTestBase` puts in its place a stand-in to which no password is known (`TestLeakedPasswordConfiguration`). The list of leaked passwords kept in the project is not replaced, so a test of a refused password takes a password from that list | `HibpLeakedPasswordServiceTest` starts WireMock, a real HTTP server on a free port of the computer, and checks the request, the reading of the answer, an error status and an answer that comes too late |
| The file storage with the S3 interface | `IntegrationTestBase` sets the kind `disk` and gives a new folder in `build/tmp/stored-files` for every run, whatever variables the computer has. `S3FileStorageIT` starts S3Mock in a container and checks that files come back whole | `S3FileStorageTest` starts WireMock and checks the address, the signature header, the repeated sending, the refusals and an answer that comes too late |
| The storage of the metrics in Grafana Cloud | `IntegrationTestBase` switches the sending off, whatever variables the computer has; the values are only counted in memory. `MetricLabelsIT` sets the two variables that switch the sending on and checks that nothing that sends metrics is started | There is none: the metrics are sent by the library Micrometer |

The prepared answers of these services are written in the test that uses them, next to the check: an answer is one or two lines, and a reader sees the request, the answer and the expectation together. There is no folder with files of answers.

Fast tests of a service that needs tables use stand-ins held in memory instead of the database. `TestRegistration`, `TestSignIn`, `TestAttempts` and `TestGroups` assemble the real services on such stand-ins; `TestClock` is a clock that stands still until the test moves it; `CapturedLog` gives the lines a class writes to the log, as lines and not as the text of the console. `TestGroups` also gives a stand-in random source, so a test knows the codes of groups and invitations in advance.

`TestMaterials` assembles the upload of materials the same way, with a file storage in memory. `TestLibrary` gives the library of materials its rows from memory, and `TestParsingCheck` adds what the check of parsing reads: the numbers of the report, the exercises and their flags, and the exercises ready for an approval. `TestAuthorCheck` holds one exercise with its task and flags for the tests of what the author confirms, corrects and excludes, and notes the order of the lock, the reading and the time. `TestPdfs` builds the PDF files of the tests in code, so a test knows the place, the font and the colour of everything on a page. These tests need no PDF of a textbook.

The parsing core is checked on real pages too. `ExerciseBlocksOfTheCheckFilesTest` compares three PDF files made of pages of open textbooks with reference results written from the pages and not from the output of the core. [Their README](../src/test/resources/pdf/parsing-check/README.md) names the books, the licences and the way the files were assembled.

Mockito, which comes with the test starters of Spring Boot, is used in two places only. `SecurityConfigTest` gives the method of the configuration a stand-in `HttpSecurity`, a class of Spring Security that only a context of Spring assembles. `MaterialUploadIT` makes the real store of materials refuse one row, which no request can bring about.

## Running

Each project has one command that runs all its tests:

| Project | Command |
|---|---|
| `ilp-backend` | `./gradlew check` |
| `ilp-frontend` | `npm run check` |

On the back end the command runs the check of the code format, the fast tests, the integration tests, the coverage check and the check of the licences of the libraries. The integration tests need Docker to be running. Parts of it can be run separately:

| Command | What it runs | Needs Docker |
|---|---|---|
| `./gradlew test` | The fast tests | No |
| `./gradlew integrationTest` | The integration tests | Yes |
| `./gradlew spotlessApply` | Rewrites the code in the agreed format | No |
| `./gradlew pitest` | The mutation tests | No |
| `./gradlew storageTrial` | The trial of the real file storage; no other command runs it | No |

## The trial of the file storage

What a file storage must do is written once, in `FileStorageContract`: `DiskFileStorageTest`, `S3FileStorageIT` and `S3FileStorageTrial` extend it, so the folder on disk, S3Mock and a real storage pass the same tests. A new implementation gets a test class that extends it too.

`./gradlew storageTrial` runs the set against the real storage named by the five variables `ILP_STORAGE_ENDPOINT`, `ILP_STORAGE_REGION`, `ILP_STORAGE_BUCKET`, `ILP_STORAGE_ACCESS_KEY` and `ILP_STORAGE_SECRET_KEY`. The values are typed in the window that runs the command and are not written to a file. Every test tries to delete every file it stored, also when one of the deletions fails. Neither the messages nor the reports of the trial hold the values: a failure names the operation, the key of the file and the code of the answer. The trial is run before another storage is taken to the platform.

## Coverage

- Coverage of the back end is measured by JaCoCo from the fast and the integration tests together.
- The threshold is 80 % of lines; `./gradlew check` fails below it. The class that starts the application and the configuration classes are not counted.
- The report is written to `build/reports/jacoco/test/html/index.html`; it shows lines, instructions and branches.
- When coverage falls below the threshold, tests are added. The threshold is not lowered and the list of classes that are not counted is not extended.

## Mutation tests

- PIT changes the code of the application in small ways, one change at a time, and runs the fast tests against every change. A change that no test notices shows a place where the tests check too little.
- The threshold is 80 % of noticed changes; `./gradlew pitest` fails below it, also at 79.99 %. The class that starts the application and the table classes are not changed.
- The report of `./gradlew pitest` is written to `build/reports/pitest/index.html`. The report of a run on GitHub, `mutation-report`, has such a page for each part, in the folders `mutation-part-1` to `mutation-part-3`.
- On GitHub three machines share the classes (`-PmutationPart=1/3` and so on), and the threshold is checked for all of them together. A new class gets into its part without a change in `build.gradle`.
- The mutation tests take longer than the other tests, so they are not a part of `./gradlew check`; they run as a job of their own on every push to a pull request and to `develop` that changes more than `.md` files.

## The saved API description

- The description of the API that is generated from the code is kept as a file: [`api/openapi.json`](api/openapi.json). The test `ApiDescriptionIT` compares the current description with this file and fails on any difference, so the API cannot change by accident.
- When the API is changed on purpose, the test fails and writes the new description to `build/api/openapi.json`. Copy that file over `docs/api/openapi.json` and commit it together with the change: the pull request then shows the change of the API as a change of this file.
- The same test fails on an address without a summary, a description or a group of its own, such as the group `user-controller` that springdoc names after a class: every address gets `@Operation` with a summary and a description, and its controller gets `@Tag` with a readable name. The check is the method `ApiDescriptionFaults.faultsOf`; the fast test `ApiDescriptionFaultsTest` shows that it finds each of these faults on its own. It also fails on a text against the rules in [Descriptions](api-conventions.md#descriptions), such as a sentence over 20 words. That check is the method `ApiDescriptionFaults.textFaultsOf`, and `ApiDescriptionFaultsTest` shows each of its faults on its own as well.

## The saved structure of the database

- The structure of the database is kept as one script: [`database/schema.sql`](database/schema.sql). The test `MigrationsIT` builds a database from the migrations, exports its structure with `pg_dump` and fails on any difference from this file, so the script cannot fall behind the migrations.
- After a migration that changes the structure the test fails and writes the new script to `build/database/schema.sql`. Copy that file over `docs/database/schema.sql` and commit it together with the migration.
- The diagrams of the schema and the data dictionary are derived from the structure too. After such a migration run `./gradlew databaseDocs` (see [`tools/database-docs`](../tools/database-docs/README.md)) and commit the files it changes together with the migration; no test fails when they fall behind.
- The same test rolls back every migration from `0048` on and compares the structure with a database that never had them, so a rollback that does not work or leaves something behind fails the checks. It does this on a database with the test data and on one built without them, as the working database is.

## The rules of the architecture

`ArchitectureTest` checks the layers, the borders of the modules, what controllers return, the type of an answer to a change, the rule of one place, the rule of the clock, the rule of the core and the rules of the modules `materials` and `practice`. An account is changed only by `Accounts`, and a learning link or a membership only by `LearningLinks`. A flag is changed by two classes and created by any, so the rule takes a list of places and lets a static method through that is given only plain values and rows of other tables. A task given to a learner is changed only by `Attempts`. These classes lock a row before changing it; tests with the database check it is the right row. A rule that finds nothing may also be a rule that cannot find anything. So the rule of one place is also tried on an example that breaks it on purpose. The package `oneplaceexample` among the tests holds an example row and its one place. The one place changes the row without the lock in several ways, such as through a static method, through a method of the parent class or after a search that only has the name of the locking one. Another class changes the row past the one place, by a call and by a reference to the method. The test expects the rule to name these mistakes, but not the change under the lock, the making of a new row or a reading.

An address that changes something and answers with a body names JSON, and nothing else, as the type of the answer in `produces`. Without it Spring learns that the client does not take the answer only after the change is saved: the client gets a refusal and may send the same again. The package `refusalsexample` holds the examples for this rule and for the rules of the refusals. The rule does not read `produces` of a class and does not see a method that writes the answer itself.

The rules of the modules `materials` and `practice`:

- a table class has no public setter and no public field that can change, not even an inherited one: a row changes only through a method named after an action. A table class is known by the package `model` or by its mark, such as `@Entity`; a row that a query fills lies in the same package and keeps the rule;
- a repository is an interface with the one parent `Repository`, so it has only the methods written in it;
- no repository deletes, neither by the name of a method (`delete...`, `remove...`) nor by a query with `DELETE` or `TRUNCATE`;
- a repository method shows what it does: it has the text of its query, or its name begins with `find`, `count`, `exists` or `save`. A query called by its name, a query inside another annotation and a call by `@Procedure` break the rule, because what they do is written elsewhere. A repository is known by its package, by its parent or by the annotation `@RepositoryDefinition`.

The library that reads JSON Schema is called only by `BodyValidator`, and the library that reads PDF only by `PdfBoxReader`, `MeasuringParser` and the classes inside them; these rules are for the whole application. The package `moduleexample` among the tests is a small module that breaks these rules, the layers and the borders on purpose, and the tests expect every mistake to be named. The table classes of `tableexample` do the same for an inherited setter and for a class in another package; they lie outside the packages of the application, or its tests would look for their table. The rules do not see a deletion made past the repositories, by `EntityManager` or `JdbcTemplate`, or by a procedure of the database that a query calls.

A link between table classes is read only when it is asked for and has no cascade. This rule is for the whole application too, but `TableLinksTest` checks it and not `ArchitectureTest`: a link has several annotations of JPA and Hibernate that change its reading, and some of them are stronger than the word `LAZY`. So the test asks Hibernate how it understood each link. It needs no database. The table class `LinkedTable` in `tableexample` has a wrong link of each kind, and two more table classes have a wrong link in the key.

The rule of the clock: a class takes the present moment only from the clock it was given, the one of `ClockConfig`. Then a test can move the time, and every moment has the precision of the database. `Instant.now()`, `System.currentTimeMillis()`, a new `Date` or a new calendar without a given date break the rule, and so does a field or a getter that Hibernate or Spring Data fills with the time, also by a mark inside another annotation; `System.nanoTime()` is free, because it only measures how long something took. The class `TimePastTheClock` in the package `timeexample` among the tests goes past the clock in these and other ways, and the test expects the rule to name each of them. The rule does not see the functions of time inside the text of a query, nor a version column of a type of time.

The rule of the core: the core of the parsing, the package `materials.parsing.core`, only computes. It gets the document as the records of the reader of PDF. Of the application it may use only these records and the common text; of Java only the functions, patterns and streams of `java.util` and those classes of `java.lang` and `java.util` that hold or compute values, such as `String`, `Math`, `List` and `Optional`. The test holds the list of them; an unchecked exception of these two packages needs no line there. Every other class breaks the rule: a file, a database, a clock, Spring, a library, another class of the application, and a class of the language such as `System`, `Thread` or `Random`. A new class of Java breaks it too until it is added to the list, so nobody has to remember every way out. A test of the core therefore needs neither Spring nor a database. The package `coreexample` among the tests holds two classes: `ReachesOutOfTheCore` leaves a core in each of these ways, and `KeepsTheBorder` uses what a core may use. The test expects the rule to name every way and nothing of the second class. The rule looks at classes and not at methods, so it does not see `Class.forName`, a file read by `getResourceAsStream`, `Math.random`, `Collections.shuffle`, the language of the computer or a parallel stream. It does not check what `common.text` or a record of the reader does either.

## The words of the database

When a table class has a column with a fixed list of words, the field is an enum, and each value of the enum names its word in the database. `DatabaseWordsIT` finds the enum fields that stand directly in the table classes and compares the words of each enum with the check constraint of its column. A word missing on either side fails the test. The same test checks that each constant carries the word of its own name: `NOT_PARSED` is `not_parsed`. So a new enum needs no test of this kind of its own. The test does not look into a group of fields such as `MaterialFile`, and a column that no class describes yet is not compared.

## The rules of the descriptions

`JavadocRulesTest` checks the descriptions in the code of the server by the rules in [the code conventions](code-conventions.md). Unlike other fast tests, it reads files: the descriptions are only in the source files of `src/main/java`.

## Checks on GitHub

The workflow `.github/workflows/checks.yml` runs on every push to the branch of a pull request into `develop` or `main`, after every merge into them, for a version tag, and by hand. A branch without a pull request is not checked, so the pull request is opened as a draft with the first push. While the branch has a conflict with its target, GitHub starts no run. A failed job makes the whole run fail, and a branch with a failed run is not merged. The jobs of the workflow, the order in which they run and the reports saved with a run are described in one place, [`pipeline.md`](pipeline.md); the check of the licences and of the known vulnerabilities is described in [`library-checks.md`](library-checks.md).
