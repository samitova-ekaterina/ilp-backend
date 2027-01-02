# Versioning of the database structure

The structure of the database is code. It is written as migrations, kept in Git next to the application and applied by a tool, never by hand. This document describes how that works and how to check it.

## The tools

| What | Choice | Why |
|---|---|---|
| Migration tool | Liquibase 5 | It records which changes a database has received and applies only the missing ones, on any database, in the same order |
| Format of migrations | Plain SQL with Liquibase comments | The SQL that runs is the SQL that is read and reviewed. Nothing is generated from another notation, and every PostgreSQL feature is available |
| Version control | Git, from the first migration | Every change of the structure has an author, a date and a message |

## How a change is made

A migration is a file in `src/main/resources/db/changelog/migrations/`, numbered in order and named after what it does, for example `0035_revision_record_part.sql`. The master file `db.changelog-master.yaml` lists the migrations in the order they are applied.

A file consists of changesets. A changeset is one logical step with an identifier and, after it, the statements that undo it:

```sql
--changeset samitava:0036-exercise-typo-tolerance
ALTER TABLE core.exercise ADD COLUMN is_typo_tolerated boolean NOT NULL DEFAULT false;
COMMENT ON COLUMN core.exercise.is_typo_tolerated IS 'Whether a typed answer with a typo is accepted. Set by the author of the material.';
--rollback ALTER TABLE core.exercise DROP COLUMN is_typo_tolerated;
```

Three rules hold for every migration.

**A migration that has been applied is never edited.** Liquibase stores a checksum of every changeset and refuses to continue if an applied one has changed. A mistake is corrected by a new migration. The history shows this honestly: migration `0024` fills a table of level steps, and migration `0031` removes that table after it turned out to repeat the CEFR levels. Both stay in the repository, and a database built from scratch passes through both.

The rule is about what a migration applies, which is what the checksum covers. The text of a rollback is not a part of the checksum, and a wrong rollback cannot be corrected by a new migration: it belongs to the changeset it undoes. So the rollbacks of the procedure of erasure in `0048` and `0049` were corrected in place when a test showed that Liquibase could not run them; what these migrations apply did not change, and a database that already has them accepts the corrected files.

**Every changeset has a rollback.** The rollback restores the structure and, where the change moved data, the data. Migration `0031` converts six columns and drops a table; its rollback recreates the table and converts the columns back.

**Rights are granted in the migration that creates the object.** A new table is not visible to the reading and writing roles until the migration says so.

Comments in migrations are written only where a decision is not obvious from the SQL, and they give the reason, not a retelling of the statement.

## What Liquibase keeps in the database

Liquibase creates two tables of its own in the schema `public`. `databasechangelog` has one row per applied changeset with its identifier, author, file, checksum and the moment it was applied; this is the version history of the database, stored in the database itself. `databasechangeloglock` prevents two runs from changing the structure at the same time.

Together with Git this gives two views of the same history: Git answers who wrote a change and why, and `databasechangelog` answers which changes a particular database has received and when.

## The history so far

| Migrations | What they did |
|---|---|
| `0001`-`0009` | The first wave of tables: schemas, reference tables, users and access, materials and parsing, lessons and homework, practice and revision, history and level, adaptation, statistics |
| `0010`-`0018` | The second and third waves: columns and tables for further stories of the product, including competitions |
| `0019`-`0024` | Reference data |
| `0025` | Roles and rights |
| `0026`-`0029` | Test data |
| `0030` | Indexes |
| `0031`-`0038` | Corrections found by reviewing the finished structure against the stories of the product |
| `0039`, `0040` | Test data for the corrected structure |
| `0041`-`0046` | Views, a function, a trigger, procedures, the materialized view |
| `0047`-`0050` | Retention of materials after an erasure and access after the end of lessons |
| `0051` | Tables for the sessions of signed-in users, kept by the library Spring Session |
| `0052`-`0054` | Registration and sign-in: the moment of e-mail confirmation, the mark of a teacher and the month of coming of age of a user; one-time links from letters; the count of failed attempts; the mark of the repeated question about the statistics consent; the removal of sessions at an erasure |
| `0055` | E-mail, password and settings: two more kinds of counted attempts, a request for a letter and a wrong current password in the settings |
| `0056` | Groups and invitations: a short random value that names a group and a learning link outside the server, a kind of counted attempt for the codes of invitations, the mark of a learner and at most one invitation of a group that is not revoked |
| `0057` | Breaks of a learning link with a teacher and the view of the answers given outside them |
| `0058` | Upload and parsing: the outcome `failed` of a run, at most one run without an outcome per material, the pages without text of a completed run, the title of an exercise and a short random value that names a material, an exercise and a flag outside the server |
| `0059` | The keys inside the bodies in one style with the API, checked inside the migration; two reasons of flags; the types "sentence transformation" and "mark words in the text" with a new way of showing; the words by which parsing recognises places in a document, by language |
| `0060` | Supporting materials of exercises: a text, a video or an audio found in the document, missing or added by the author, and the link of an exercise to them within one run of parsing |
| `0061` | Version 1.1 of the policy, the terms of use with the section about uploaded materials, and the moment the rights to a material were confirmed |
| `0062` | A dependency between two exercises only within one run of parsing |
| `0063` | The scales of an exercise as rows of a link instead of one column, the scales of a type of exercises, and the rule "an approved exercise has a scale" kept by a function and two deferred constraint triggers |
| `0064` | Reference data of the scales: what each of the 34 types of exercises trains by itself, and the English words by which the scales of an exercise are recognised |
| `0065` | The tasks given to learners: at most one open per learner, with the moment of the issue and the reason of the closing, and a unique pair of a learning link and its learner for the reference to both |

In total there are 65 migration files with 179 changesets, of which 8 are test data.

## How to check it

**From scratch.** The strongest check of a set of migrations is to apply all of them to an empty database. This was done repeatedly during the work, on a second database of the same server, each time ending with every changeset applied and no error. The commands are in [README.md](README.md).

**Rollback.** Every migration from `0021` on was also rolled back and applied again on a test database by hand, and the structure after the rollback was compared with the structure before the migration. Now a test does this: on every run of the checks `MigrationsIT` rolls back every migration from `0048` on through Liquibase, compares the structure with that of a database to which these migrations were never applied, and applies them again. It does so twice: on a database with the test data and on one built without them, as the working database is. The check by hand had not noticed two faults in the rollbacks of the procedure of erasure, which the test found; they are recorded in [the list of defects found by tests](../defects-found-by-tests.md).

The rollbacks of `0058`-`0062` do one of two things, and which one is known in advance. Some stop with an error of the database while a value they would remove is in use: the outcome `failed` while a run has it, the two new reasons of flags while a flag has one, the two new exercise types while any row with a key that forbids the deletion refers to one (an exercise, an answer, a statistics event, an item of an adaptation proposal, a competition; the links between types go with the types), the display mode `mark_in_text` while a type that is left has it, version 1.1 of the policy while a consent refers to it, and the renaming of keys back when one object has both names or two names of one list `required` in a type schema would become one. The others remove what their migration added, because the earlier structure has no place for it: the titles of exercises, the lists of pages without text, the short codes of materials, exercises and flags, the supporting materials with their links to exercises, the moments the rights to a material were confirmed and the recognition words. The rollback of `0062` removes only the repeated run of a dependency and gives the dependency its earlier keys. Rolled back on a working database, they lose these data; they are meant for a database where the data are not used yet. Tests run the rollback of the outcome `failed` on a database with such a run, and the renaming of keys in both directions on objects with both names and on such lists, and expect the refusal. The rollback of `0063` gives an exercise back one scale, the first of its scales in the order of the chart, and the others are lost; the rollback of `0064` removes the pairs of types and scales and the English words of the scales. The rollback of `0065` removes the issued tasks, open and closed; the answers are in another table and stay.

Two things follow from these faults for every changeset that creates or replaces a procedure or a function. Its header says `rollbackSplitStatements:false`, or Liquibase cuts the text of the rollback at every semicolon inside the body. And the body in its rollback has no comments: Liquibase removes comments from what it applies and keeps them in a rollback, so a rollback with comments would restore a procedure whose text differs from the one the earlier migration created.

**Without test data.** The structural migrations were applied without the test data to make sure that none of them depends on a test row.

To see the state of a database:

```
liquibase status
liquibase history
```

To roll back the last changeset:

```
liquibase rollback-count --count=1
```

## The structure as one script

The migrations are the source of the structure. For reading the structure in one piece, the file `schema.sql` in this folder contains it as a single SQL script, exported from a database built by the migrations:

```
pg_dump -U ilp_owner --schema-only --no-owner --schema=core --schema=stats ilp > schema.sql
```

The script is derived and is regenerated after a migration; it is never edited by hand.

A test keeps the script true. On every run of the checks `MigrationsIT` builds a database from the migrations with PostgreSQL 17.5 in a container, runs this command in it and compares the result with `schema.sql`. After a migration that changes the structure the test fails and leaves the new script in `build/database/schema.sql`; that file is copied over `docs/database/schema.sql` and committed together with the migration, so the pull request shows the whole change of the structure in one file.

## The diagrams and the data dictionary

The diagrams in [schema.md](schema.md) and the sections of the tables in [data-dictionary.md](data-dictionary.md) are derived from the structure as well and are never drawn or typed by hand. The program in [`tools/database-docs`](../../tools/database-docs/README.md) builds them from a database made by the migrations:

```
./gradlew databaseDocs
```

The command starts PostgreSQL 17.5 in a container, applies every migration with the test data, writes the files that changed and prints the counts this documentation quotes. It is run after a migration that changes the structure, and the files it changed are committed together with the migration. Unlike `schema.sql`, no test fails when they fall behind.
