# Logical schema

The diagrams are generated from the database catalogue after all migrations by the program in [`tools/database-docs`](../../tools/database-docs/README.md), so they show the database as it is. An arrow goes from the table that holds a foreign key to the table it refers to.

## Overview

The database has 68 tables. The 66 tables of the product are grouped into nine blocks; the two service tables of the library that keeps sessions stand apart and are described [at the end](#service-tables-of-the-session-library). A block is a group of tables that serve one part of the product, and its colour is the same in every diagram below. Each box lists the tables of the block. An arrow from one block to another means that tables of the first refer to tables of the second, and the number on the arrow says how many foreign keys do so. Arrows to the reference data are drawn in light grey so that the main structure stays visible. The relationships between individual tables are shown in the diagrams of the blocks further down.

![Overview](img/schema-overview.svg)

| Colour | Block | Tables | What it holds |
|---|---|---|---|
| `#FFF2CC` | Reference data | 13 | Fixed lists filled by migrations. The application only reads them. |
| `#DAE8FC` | Users and access | 17 | Accounts, consents, groups and the learning link: the pair of a learner and a teacher, or a learner and their own course. Almost everything a learner does hangs on a learning link. |
| `#D5E8D4` | Materials and parsing | 17 | Uploaded PDF materials and what parsing produced from them: exercises, their tasks, the scales the exercises train, flags on doubtful places, supporting texts and recordings, images and words. |
| `#E1D5E7` | Lessons and homework | 6 | What a teacher shows in a lesson and assigns as homework. |
| `#F8CECC` | Practice and revision | 4 | Tasks given to learners, their answers and the state of spaced repetition. |
| `#FFE6CC` | History and level | 4 | The level of a learner on four scales, its changes, errors noticed in speech and notes of the teacher. |
| `#D0E0E3` | Adaptation | 2 | What the system proposes to give next, to make harder or to return to revision. |
| `#EAD1DC` | Competitions | 2 | Competitions in a lesson and between learners of the same level. |
| `#E6E6E6` | Anonymous statistics (schema stats) | 1 | Events without personal data, linked to a learning link only through a random code. |

## How to read the block diagrams

- Each diagram shows the tables of one block with all their columns. Tables of other blocks that are connected to it are shown as a name only, in the colour of their own block.
- `PK` marks the primary key, `FK` a foreign key column, `?` a column that may be empty.
- The label on an arrow is the foreign key column without `_id`.
- Types, constraints and descriptions of every column are in [data-dictionary.md](data-dictionary.md).

## Main relationships

| Kind | Example | How it is stored |
|---|---|---|
| One to many | `material` → `parsing_run` → `exercise` → `task` → `answer` | A foreign key in the child table |
| Many to many, plain pair | `homework` and `exercise` through `homework_exercise`; `task` and `word` through `task_target_word`; `exercise` and `scale` through `exercise_scale` | A link table whose primary key is the pair of foreign keys |
| Many to many with history | `learning_link` and `study_group` through `group_membership`: a learner may leave a group and come back | A link table with its own `id`, dates and a partial unique index on the open membership |
| One to one | `learning_link` and `course` for a self-directed learner; `learning_link` and `learning_link_pseudonym` | A foreign key with a unique constraint |
| One of two parents | `flag` belongs to a `task` or to an `exercise`; `lesson` belongs to a `study_group` or to a `learning_link` | Two nullable foreign keys and a `CHECK` that exactly one is filled |
| Self-reference | `folder.parent_folder_id`; `exercise.source_exercise_id` | A foreign key to the same table |
| Reference value | `exercise.exercise_type_id`, `scale_level.current_cefr_level_id` | A foreign key to a reference table, `ON DELETE RESTRICT` |
| No relationship on purpose | `stats.statistics_event.link_code` | A plain `uuid`, not a foreign key: this is what makes the statistics anonymous |
| No relationship on purpose | `core.failed_attempt.subject_hash` | A hash of an e-mail address, not a foreign key to a user: failed attempts are counted also for an address nobody has registered |

## Reference data

Fixed lists filled by migrations. The application only reads them.

![Reference data](img/schema-reference.svg)

## Users and access

Accounts, consents, groups and the learning link: the pair of a learner and a teacher, or a learner and their own course. Almost everything a learner does hangs on a learning link.

![Users and access](img/schema-users.svg)

## Materials and parsing

Uploaded PDF materials and what parsing produced from them: exercises, their tasks, the scales the exercises train, flags on doubtful places, supporting texts and recordings, images and words.

![Materials and parsing](img/schema-materials.svg)

## Lessons and homework

What a teacher shows in a lesson and assigns as homework.

![Lessons and homework](img/schema-lessons.svg)

## Practice and revision

Tasks given to learners, their answers and the state of spaced repetition.

![Practice and revision](img/schema-practice.svg)

## History and level

The level of a learner on four scales, its changes, errors noticed in speech and notes of the teacher.

![History and level](img/schema-history.svg)

## Adaptation

What the system proposes to give next, to make harder or to return to revision.

![Adaptation](img/schema-adaptation.svg)

## Competitions

Competitions in a lesson and between learners of the same level.

![Competitions](img/schema-competitions.svg)

## Anonymous statistics (schema stats)

Events without personal data, linked to a learning link only through a random code.

![Anonymous statistics (schema stats)](img/schema-statistics.svg)

## Service tables of the session library

The sessions of signed-in users are kept by the library Spring Session in two tables of the schema `core`: `spring_session` and `spring_session_attributes`. They are not drawn in the diagrams: no table of the product refers to them and they refer to none, so each would be a box without arrows. The only relationship is between the two: a row of `spring_session_attributes` belongs to a session through `session_primary_id` and is deleted with it.

Their columns are listed in [data-dictionary.md](data-dictionary.md#service-tables-of-the-session-library). Why they look different from the other tables is explained in [architecture-decisions.md](architecture-decisions.md#tables-of-a-library).
