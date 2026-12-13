# The diagrams and the data dictionary of the database

The program `database_docs.py` builds two parts of the [database documentation](../../docs/database/README.md) from the database itself, so that they show the structure the migrations made:

- the diagrams of [schema.md](../../docs/database/schema.md): the overview of the blocks and one diagram of each block, `docs/database/img/schema-*.svg`;
- the section of every table in [data-dictionary.md](../../docs/database/data-dictionary.md): its columns, types, keys, constraints and indexes, with the comments stored in the database.

Everything else in the documentation is written by hand. At the end the program prints the counts that the texts of the documentation quote.

## How to run it

In the root of the repository, with Docker running:

```
./gradlew databaseDocs
```

On Windows the command is `.\gradlew.bat databaseDocs`.

The command starts PostgreSQL 17.5 in a container, as the integration tests do, and applies every migration together with the test data. Then it builds the image of this folder and runs the program in a container that shares the network of the database. The files the program changed are copied into `docs/database`; a file that came out the same stays as it was. The first run downloads `ubuntu:24.04` and installs Python, Graphviz and the DejaVu fonts into the image `ilp-database-docs`, which Docker keeps for the next runs.

## After a migration

1. A new table is added to one block in the table "Tables by block" at the top of `data-dictionary.md`. The program reads the blocks from there and refuses to run while a table stands in no block or in two. A new block also needs a heading `## <block>` with an introduction in the dictionary, an entry in `BLOCKS` and `LAYOUT` of the program and a section in `schema.md`.
2. `./gradlew databaseDocs` builds the diagrams and the dictionary.
3. The printed counts are compared with the numbers in the texts: where each of them is quoted is listed below.
4. The changed files are committed together with the migration.

## The counts and where they are quoted

The files without a folder are in `docs/database`.

| Count | Quoted in |
|---|---|
| Tables | `README.md` of the repository, `README.md`, `data-dictionary.md`, `schema.md`, `roles-and-access.md`, `reference-and-test-data.md` |
| Tables in `core` and in `stats` | `data-dictionary.md` |
| Tables in the drawn blocks and in each block | `schema.md` |
| Columns, and those that do not accept an empty value | `README.md`, `integrity-and-transactions.md` |
| Primary keys, foreign keys by their action on delete, unique constraints, partial unique indexes | `integrity-and-transactions.md` |
| Foreign keys | `README.md` of the repository, `README.md`, `indexes.md`, `integrity-and-transactions.md` |
| Foreign keys by the index that serves them, `ix_` indexes | `indexes.md`; the `ix_` indexes also in `README.md` |
| Unique constraints together with the unique indexes besides them | `README.md` |
| Check constraints | `README.md` of the repository, `README.md`, `integrity-and-transactions.md` |
| Views, materialized views, functions, procedures, triggers | `README.md` of the repository, `README.md` |
| Migration files, the last one, changesets and those with test data | `README.md` of the repository (the summaries of `liquibase update`), `README.md`, `versioning.md`; the last migration also in `data-dictionary.md` |
| Tables with rows and the rows in them | `reference-and-test-data.md` |
| Tables the reading role reads and the writing role changes | `roles-and-access.md` |

## How to run it without Gradle

```
python3 database_docs.py --database "host=<host> port=<port> dbname=ilp user=ilp_owner" --docs ../../docs/database
```

The password is read from the environment variable `PGPASSWORD`, never from the command line. The program needs Python 3 with `psycopg2` and Graphviz. A diagram comes out the same byte for byte only with the Graphviz, Pango and DejaVu fonts of Ubuntu 24.04, because a box is as wide as its text in the font; the image of this folder has them.

## The layout of the diagrams

The colours of the blocks are set in `BLOCKS`, the distances of each diagram in `LAYOUT`: between ranks of tables and between neighbours in a rank. From a database built by the migrations of 4 December 2026 the program with these values draws again, byte for byte, all ten diagrams saved by then.
