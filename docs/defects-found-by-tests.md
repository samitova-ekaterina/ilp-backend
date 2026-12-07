# Defects found by automated tests

This list keeps every defect that an automated test found in `ilp-backend` or `ilp-frontend`: what was wrong, which test found it and how it was fixed. It shows what the tests are worth and where the code was weak.

## How to add a record

Add a row at the bottom of the table when a test fails because of a real defect in the code, in the settings or in a migration. A test that failed because the test itself was wrong is not a defect and is not recorded.

- **Date** - the day the defect was found.
- **Project** - `ilp-backend` or `ilp-frontend`.
- **Found by** - the name of the test or of the check, as it is written in the code.
- **What was wrong** - the behaviour that was observed and the behaviour that was expected.
- **Fix** - what was changed, with the number of the commit or of the pull request.

## Records

| Date | Project | Found by | What was wrong | Fix |
|---|---|---|---|---|
| 2026-11-22 | `ilp-backend` | Job "Libraries: licences and vulnerabilities" of the workflow `checks.yml` | Every job downloaded all libraries again on every run: the jobs shared one cache, and it was saved by the job that needs almost no libraries. With two runs for one commit the library repository answered "429 Too Many Requests" and the run failed before any check started. Expected: a job downloads a library once and takes it from the cache afterwards | Every job has a cache of its own (pull request #33) |
| 2026-11-23 | `ilp-backend` | Load measurement `load/first-measurement.js`, limit on the response time of the list of languages | Five minutes after a new deployment went live, the first five requests for the list of languages, sent at once, took about 11.5 seconds each; the limit is 1 second and the usual time is about 70 ms. Expected: the first requests after a start of the application are not many times slower than the others | Not fixed in the application. The cause is not established: the likely one is the cold start on the free plan with a tenth of a processor, but its parts were not measured apart (see `docs/load-testing.md`). The measurement now sends waking requests first and reports the first requests of the run apart (pull request #94); whether to warm the application at start-up or to keep the service awake is decided before the submission to the experts |
| 2026-12-04 | `ilp-backend` | `MigrationsIT`, the test that rolls a migration back and compares the structure of the database | The rollback of a migration that replaces the procedure of erasure did not work through Liquibase, for two reasons. Liquibase cut the text of the rollback at every semicolon inside the body of the procedure, and the database refused the pieces ("Unterminated dollar quote"). With the cut switched off, the rollback restored a procedure whose text differed from the one the earlier migration creates: Liquibase removes comments from what it applies and keeps them in a rollback. Expected: a rollback returns the database exactly to the state before the migration. The rollbacks of the migrations `0048` and `0049`, written before the test existed, had both faults | The three changesets say that their rollback is run in one piece (`rollbackSplitStatements:false`), and their rollbacks carry no comments: in `0054` before it was first committed, in `0048` and `0049` together with this record (issue #50). What the migrations apply did not change. The test now rolls back every migration from `0048` on, not only the last one |
| 2026-12-03 | `ilp-frontend` | Mutation tests (Stryker) of the request layer, file `src/shared/services/request.ts` | The handler of an error answer whose body is not JSON covered two steps, the reading of the body and the check of its fields, though only the reading can fail: a change of the check inside the handler was noticed by no test. Expected: an error handler covers only the step that can fail | The handler covers only the reading of the body; the behaviour did not change (pull request #160 of `ilp-frontend`) |
| 2026-12-04 | `ilp-frontend` | Command `npm run libraries:audit` (`npm audit --audit-level=critical`) | The package `cross-spawn` 7.0.6, which the generator of the API types, ESLint and Stryker bring in, has a known critical vulnerability (GHSA-ghv9-86vm-4v8m). The package belongs to the build and check tools and does not go into the application. Expected: no installed package has a known critical vulnerability | The version of `cross-spawn` is fixed at 7.1.2 by `overrides` in `package.json` (pull request #160 of `ilp-frontend`) |
