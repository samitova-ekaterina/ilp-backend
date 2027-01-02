# Data integrity and transactions

The rule behind this database is that a wrong row should be impossible to store, not merely unlikely. The application checks what a user types, but the last line of defence is the database itself: whatever path the data take, the same constraints apply. This document goes through the kinds of rules the database enforces and then through the places where several changes must happen together.

## What the database refuses to store

| Kind of rule | How many | What it protects | Example |
|---|---|---|---|
| Primary key | 68, one per table | Every row can be addressed | `pk_answer` |
| Foreign key | 132 | A row cannot point to something that does not exist | `fk_answer__task`: an answer always belongs to an existing task |
| `NOT NULL` | 315 of 445 columns | A value that must be known is known | `answer.answered_at` |
| Unique constraint | 57 | What is unique by meaning stays unique | `uq_app_user__email` |
| Partial unique index | 9 | Uniqueness that holds only for some rows | `uq_group_membership__active`: one open membership per learner and group |
| Check constraint | 128 | Values and combinations of values make sense | `ck_homework__due_after_assigned` |
| Constraint trigger | 2 | A rule that reads another table | `trg_exercise__approved_has_scale`: an approved exercise has a scale |

### Empty values have a meaning

A column accepts an empty value only when emptiness says something, and the comment of the column states what. `lesson.ended_at` is empty while the lesson is in progress; `scale_level.current_cefr_level_id` is empty while there are no data for that scale, and the screen shows "no data" instead of a guessed level. States that have a moment of occurrence are stored as that moment and not as a flag: an archived exercise has `archived_at`, a revoked invitation has `revoked_at`. One column then answers both whether it happened and when.

### Values from fixed lists

A status or a kind is stored as text with a check constraint that lists the allowed values, for example `ck_answer__result` allows `correct`, `incorrect` and `awaiting_review`. The database rejects a misspelt value, and adding a new one is a small migration. Lists that carry more than a name, such as exercise types or CEFR levels, are reference tables, and rows refer to them by foreign keys with `ON DELETE RESTRICT`, so a value in use cannot be removed.

### Rules about several columns

Many rules concern a combination of columns, and these are the ones an application most easily gets wrong.

| Rule | Constraint | What it prevents |
|---|---|---|
| Exactly one of two parents is set | `ck_flag__one_target`, `ck_lesson__one_target`, `ck_image__one_target`, `ck_feature_toggle__one_target`, `ck_presentation_item__one_target` | A flag attached both to a task and to an exercise, or to neither |
| An end is not before its start | `ck_lesson__ended_after_started`, `ck_learning_link__ended_after_started`, `ck_consent__withdrawn_after_given` and others | A lesson that ended before it began |
| A link with a teacher has the teacher while it is open | `ck_learning_link__teacher_present` | An active link pointing to nobody |
| The kind of a link agrees with its columns | `ck_learning_link__kind_consistency` | A self-directed link with a teacher, or a link with a teacher that owns a course |
| A competition is either held in a lesson or matched by level | `ck_competition__lesson_or_matched` | A competition in a lesson with a number of scored tasks that could contradict the exercise, or one outside a lesson without that number |
| Access after the end belongs to a closed link with a teacher and lasts at most 365 days | `ck_learning_link__access_after_end` | Access left on an open or a self-directed link, or for an unlimited time |
| A material without an owner has a day of deletion, and only such a material has one | `ck_material__ownerless_is_retained` | A material kept forever after its owner erased the account |
| Only an adult acts as a teacher | `ck_app_user__teaches_only_adult` | A teacher aged 14 to 17 |
| The month of coming of age is kept only for a user aged 14 to 17 and is the first day of a month | `ck_app_user__adult_from_only_minor`, `ck_app_user__adult_from_first_day` | A day left on an adult, or a day of the month, which would tell more of the date of birth than the month |
| Active time is not longer than response time | `ck_answer__active_time_within_response` | An impossible measurement |
| The ease factor does not fall below 1.30 and the interval below one day | `ck_revision_record__ease_min`, `ck_revision_record__interval_positive` | A broken state of spaced repetition |
| Only a run of parsing that completed has the list of pages without text, and the list holds only page numbers above zero | `ck_parsing_run__pages_without_text_when_completed`, `ck_parsing_run__pages_without_text_positive` | A list on a run that is still going or broke, read as "every page has text", or a page 0 or an empty element in the list |
| A supporting material holds what its kind and origin need: a text has its text, a video or an audio its address, one that was not found only its name; only one found in the document has a page; the author adds only a link to a video or an audio | `ck_support_material__text_or_address`, `ck_support_material__missing_has_only_a_title`, `ck_support_material__page_from_the_document`, `ck_support_material__author_gives_a_link` | A video without an address shown to a learner, a missing material that pretends to have content, or a text in the place of the link the author was to add |
| Only a word that names a scale has a scale | `ck_recognition_word__scale_when_named` | A word of parsing that would also change the scales of an exercise |

### A rule about two tables

An approved exercise must have at least one scale, and its scales are rows of another table, `core.exercise_scale`. A check constraint sees only its own row, so this rule is kept by two constraint triggers that call one function. They judge at the end of the transaction: the status and the scales may be written in any order, and the refusal has the SQLSTATE of a check constraint, 23514. How the rule holds when two transactions change one exercise at once is described in [database-objects.md](database-objects.md#the-rule-that-an-approved-exercise-has-a-scale).

### Uniqueness that depends on a condition

Some rules cannot be written as an ordinary unique constraint, because they hold only for rows in a certain state.

| Index | Rule |
|---|---|
| `uq_consent__active` | A user has one consent in force of each kind; withdrawn consents stay as history |
| `uq_group_membership__active` | A learner has one open membership in a group, but may leave and come back |
| `uq_invitation__not_revoked` | A group has one invitation that is not revoked; revoked invitations stay as history in any number |
| `uq_learning_link__open_triple` | One open link per learner, teacher and language |
| `uq_learning_link__open_self_directed` | A self-directed learner has one open course per language. The previous index does not cover this, because the teacher is empty in such a link and empty values never collide |
| `uq_material__folder_part` | Parts of a book are numbered without repetition inside a folder |
| `uq_parsing_run__open` | A material has one run of parsing without an outcome; finished runs stay as history in any number |
| `uq_task_issue__one_open` | A learner has at most one task open, in whichever learning link; closed ones stay as history in any number |
| `uq_topic__catalogue_name` | A topic of the common catalogue has a unique name; private topics are unique per owner |

A word of parsing is unique per language and purpose regardless of letter case: `uq_recognition_word__phrase` is a unique index on the lower-case text, because the words are searched without letter case and `Example` and `example` are one word.

One rule goes the other way. A revision record is unique per learning link, task and part of the task, and the part is empty when a task has a single part. `uq_revision_record__link_task_part` is declared with `NULLS NOT DISTINCT`, so two records with an empty part for the same task are rejected as duplicates.

### What happens to dependent rows on delete

Every foreign key states what happens when the row it points to is deleted. There is no foreign key left with the default behaviour.

| Action | How many | When it is used | Example |
|---|---|---|---|
| `CASCADE` | 75 | The child has no meaning without the parent | Tasks go with their exercise, answers with their learning link |
| `RESTRICT` | 41 | The parent must not disappear while it is in use | A reference value, a word used by a task, a folder with subfolders |
| `SET NULL` | 16 | The child keeps its meaning without the parent | An answer stays when its homework assignment is removed; a closed link stays when the teacher erases the account |

In everyday work nothing is deleted at all: an exercise is archived or excluded, an invitation is revoked, a link is closed. Real deletion is performed only by the procedure that erases personal data and by the clean-up of retained materials, both described in [personal-data.md](personal-data.md).

### Values repeated on purpose

The structure is in the third normal form with five deliberate exceptions, each guarded so that the copies cannot diverge or are not meant to stay equal.

| Where | What is repeated | Why it is safe |
|---|---|---|
| `pronunciation_choice.language_id`, `word_pronunciation.language_id` | The language of the pronunciation variant and of the word | The column takes part in composite foreign keys, so the database rejects a British variant attached to a Russian word. The repetition also makes "one choice per language" enforceable |
| `exercise_support_material.parsing_run_id`, `exercise_dependency.parsing_run_id` | The run of parsing of the two linked rows | Both foreign keys of each link take the column together with the row they point to, so the database refuses a link between a supporting material and an exercise, or a dependency between two exercises, of two different runs, also of the same document |
| `task_issue.learner_user_id` | The learner of the learning link | The composite foreign key takes the column together with the link, so the database refuses a learner who is not the one of the link. The repetition makes "one open task per learner" enforceable across two links |
| `stats.statistics_event` | Exercise type, scale and level at the moment of the event | An event is a snapshot. It must keep the level the learner had then, and it must not refer to the learning link at all |
| `stats.mv_statistics_summary` | Aggregates of the events | A materialized view is derived data by definition and is rebuilt from the events |

## Transactions

A constraint protects one row or one relationship. A transaction protects a change that spans several rows: either all of it is stored or none.

| Change | Why it must be one transaction | Who guarantees it |
|---|---|---|
| An answer, the update of its revision record and its statistics event | Otherwise the schedule of repetition and the statistics would disagree with the answers | The application writes the three in one transaction; one database makes this possible |
| A change of the current level and its record in the history | A level must never change without a trace | The trigger `trg_scale_level__log_level_change` writes the record inside the same statement, so no code path can skip it |
| The approval of the ready exercises of a material and the rows of their scales | An approved exercise without a scale would count for no scale of the learner. A failure in the middle must not leave a part of the exercises approved, and two approvals at once must not write the scales twice | The application approves all ready exercises in one transaction under the lock of the row of the material, at read committed. It checks the bodies of all of them first and writes nothing when one is damaged. The scales are written once: an answer corrected after the approval does not count them anew. The constraint triggers `trg_exercise__approved_has_scale` and `trg_exercise_scale__approved_has_scale` judge at the end of the transaction, after the function has locked the row of the exercise: of two transactions that would break the rule only together, the second waits for the first and is refused |
| Erasure of personal data | A half-erased account is worse than an untouched one | The procedure `core.erase_personal_data` runs in the transaction of the caller and contains no commit. A test with a failure injected at the last step left every row in place and the request still marked as confirmed |
| A migration | A structure changed halfway cannot be repaired by hand reliably | PostgreSQL runs data definition statements inside transactions, and Liquibase applies each changeset in its own transaction. A failed changeset leaves nothing behind |
| A change of an account: the password, the address, the profile, the mark of a teacher, the answer about statistics | Two requests at once must not write over each other: a copy of the row read before a new password was saved would bring the earlier password back | The application locks the row of the user (`SELECT ... FOR UPDATE`) at the start of every such operation and reads the row under the lock. The operations with one-time links lock the user first and the link after it, always in this order, so two of them never wait for each other. A change asked for in a session is written only when the row under the lock still holds the password and the address the session was let in by: a password set in the meantime by a letter, or an address corrected on another device, is not written over, and the request is refused. A link to confirm an address is given only when the row under the lock holds no confirmation yet. The moment of a change of an account, of a link and of a counted attempt is read after the locks the operation waits for, so the stored history keeps the order the changes were saved in: a consent is never withdrawn before it was given, a link is never closed at a moment before it was made |
| A correction of an e-mail address that is not confirmed and the closing of the links sent to the earlier address | A link sent to the earlier address must not confirm the new one | The application writes both in one transaction |
| Joining a group by its invitation, leaving a group and removing a learner from it | Two requests at once must not give a learner two memberships of one group or two open links with one teacher in one language, must not let a learner in by an invitation revoked in the meantime, and must neither leave a learning link open after its last group nor close it while it is still in a group | The application locks the rows always in one order: the account first, then the group, then the learning link; leaving and removing lock the group and then the link. The invitation is read under the lock of its group, so a revocation and a joining wait for each other, and the moment of the change is read after the locks. One class of the application changes the learning links and the memberships, and one class changes the accounts, each only under the lock of the row it changes: a test of the architecture (`ArchitectureTest`) fails when other code changes them or a change is made without the lock. The tests with the database check which row is locked |
| A material for the user alone: its row, and with the first one in a language the own course and its learning link | A course without its link would be found by nobody, and a link without a material would show an empty course. Two first uploads at once must not open two courses | The application writes them in one transaction, after the file is saved in the storage. The unique index `uq_learning_link__open_self_directed` refuses the second course; the application then repeats the operation once, finds the course of the other request and puts the material into it. When the database refuses the row or the operation fails before its end, the file is deleted; a file that could not be deleted is written to the log as `orphan-file`. When only the answer to the end of the operation is lost, the row may be there, so the file stays and is written to the log as `possible-orphan-file` |
| A confirmation of a flagged place; a correction of the answers of a task and the closing of its flags | A flag closed without its answer would let an exercise look ready. Two corrections of one task at once must not write over each other, and of two confirmations of one place only one may succeed | The application writes them in one transaction. It finds the number of the material, locks the row of the material and only then reads the flag and the task, so a later request sees what the earlier one has saved. Corrections of different parts of one task are both kept. Of two corrections of one part the later one stays, because it gives the whole list of answers of the part. All changes of the exercises of one material wait for each other, and those of different materials do not. A test of the architecture (`ArchitectureTest`) fails when another class changes a flag or a task, or one of these two does it without the lock |
| The exclusion of an exercise and its return | The change writes the whole row of the exercise: a copy read before another change was saved would bring the earlier status back | The application locks the row of the material first, as above, and reads the exercise under the lock. Only this class and the one that approves exercises change them, each under the lock, and `ArchitectureTest` checks it. The flags of the exercise are not touched: the numbers leave them out while it is excluded |
| The next task of a learner: the closing of the open one that can no longer be answered, and the new row | A learner has at most one open task. A closing saved without the next row is no harm, but the next row before the closing would be refused, and of two requests at once only one may give a task | The application writes both in one transaction. It finds the number of the open row, locks the row, closes it and only then asks whether the new public code is free: this question sends the closing to the database before the new row. The choice of the task and what the learner sees of it come from one query, so a change by the author during the choice is seen as a whole or not at all. When two requests at once both write a row, the unique index `uq_task_issue__one_open` refuses the second one. Its transaction is undone, and the answer is 409 `practice.attempt-already-open`. When both find no task after the closing, neither writes a row, and both are answered 204. `ArchitectureTest` fails when another class changes the row or this one does it without the lock |
| Refreshing the statistics summary | Readers must not see an empty or half-built summary | `REFRESH MATERIALIZED VIEW CONCURRENTLY` replaces the content in one step without blocking readers |

The default isolation level of PostgreSQL, read committed, is sufficient for these cases. The rule of the scales needs exactly this level: in a `REPEATABLE READ` or `SERIALIZABLE` transaction its function refuses to judge, see [database-objects.md](database-objects.md#the-rule-that-an-approved-exercise-has-a-scale). Five rules that could be broken by simultaneous sessions, one open link, one open membership, one invitation of a group that is not revoked, one run of parsing without an outcome per material and one open task of a learner, are also enforced by unique indexes, which hold under any isolation level: if the application ever failed to take its locks, the second session would receive an error instead of creating a duplicate.

An answer to a request that changes nothing and is built from several reads is read in one read-only transaction at repeatable read. Such answers are the account of the signed-in user ("who am I", its roles included), the learning links of a learner, a group of a teacher with its members, the list of the groups, a page of the list of materials with the number of all of them, the report of parsing of a material, its flagged places and its exercises, one exercise with its tasks, and the open task of a learner. All its reads see one snapshot, and the answer never mixes states before and after a change.

## How the rules were checked

Every rule added after the first version of the structure was tested from both sides on a database with test data: a row that must be accepted and a row that must be rejected. Each migration was also applied to an empty database, rolled back and applied again. The scenario queries in [scenario-queries.sql](scenario-queries.sql) confirm that the tables answer the questions the product asks.
