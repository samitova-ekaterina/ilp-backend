# Database objects: views, functions, triggers and procedures

Most of the logic of ILP lives in the application. A small part was placed in the database on purpose, in the cases where the database is the only place that can guarantee the rule: where a change must leave a trace whatever code makes it, where several tables must change together, or where the same calculation would otherwise be repeated in every query. Each object is created by a migration, which also grants the rights to it.

| Object | Kind | Migration | In one sentence |
|---|---|---|---|
| `core.v_revision_queue` | View | `0041`, `0049` | What a learner may revise, and whether it is due today in the learner's time zone |
| `core.v_app_user_masked` | View | `0042` | Users with masked e-mail address and name |
| `core.v_note_masked` | View | `0042` | Notes without their text |
| `core.v_material_expiring` | View | `0048` | What a learner is about to lose after a teacher erased the account |
| `core.v_answer_outside_breaks` | View | `0057` | The answers of a learning link given while it went on, without its breaks |
| `stats.mv_statistics_summary` | Materialized view | `0046` | Anonymous statistics by month, exercise type, scale and level |
| `core.next_revision` | Function | `0043` | The next interval and ease factor of spaced repetition |
| `core.log_level_change` with `trg_scale_level__log_level_change` | Trigger function and trigger | `0044` | Records every change of a level |
| `core.check_approved_exercise_has_scale` with `trg_exercise__approved_has_scale` and `trg_exercise_scale__approved_has_scale` | Trigger function and two constraint triggers | `0063` | Refuses a transaction that leaves an approved exercise without a scale |
| `core.erase_personal_data` | Procedure | `0045`, `0048`, `0049`, `0054` | Executes a confirmed erasure request |
| `core.purge_retained_materials` | Procedure | `0048` | Deletes retained materials whose period is over |
| `stats.refresh_statistics_summary` | Procedure | `0046` | Refreshes the summary without blocking readers |

## The revision queue

The queue of a learner for a day is the central screen of the product, and the question "what is due today" has a trap in it: today begins at a different moment for a learner in Vilnius and a learner in Lisbon. The view computes the current day in the time zone stored for the user and compares the next revision day with it, so the rule is written once instead of in every query of the application.

The view leaves out what must not be offered: records that are deferred, records of exercises that were excluded or archived, and records of closed learning links. A closed link stays in the queue only while the access left by the teacher lasts, and in that case the column `link_access_until` tells the screen until when. The daily limit of the learner is applied by the query that reads the view.

## Masked views

`core.v_app_user_masked` and `core.v_note_masked` give the reading role a way to work with users and notes without seeing personal data. They are described together with the rest of the protection in [personal-data.md](personal-data.md).

## The view of expiring materials

When a teacher erases the account, materials that learners worked with are kept for a limited time. `core.v_material_expiring` answers the question the learner would ask: what exactly will disappear and when. For every learning link it gives the material, the last day it is kept and the number of the learner's answers and revision records that will go with it.

## The view of answers outside the breaks

A learner who leaves the last group of a teacher and joins a group of the teacher again later goes on with the same learning link, and the time away is kept as a break in `core.learning_link_break`. What the learner did meanwhile is not the work of the group. `core.v_answer_outside_breaks` gives the answers without those given within a break of their link and without those given after the end of a closed link, so a screen of the teacher that reads the answers through it does not show work done away from the group. A break includes its first moment and not its last: an answer given at the moment the learner came back belongs to the link.

The view is created with `security_invoker`: it is read with the rights of the one who asks and not of its owner, so reading through it gives no more than reading `core.answer` itself.

## The statistics summary

`stats.mv_statistics_summary` aggregates the events by month, exercise type, scale and level: the number of events, of correct ones, of first attempts, of fast and slow answers, and the number of different learning links behind the group. Reports read this summary instead of the event table, which only grows.

It is a materialized view because its content changes slowly and is read often. The procedure `stats.refresh_statistics_summary` rebuilds it with `REFRESH MATERIALIZED VIEW CONCURRENTLY`, which requires the unique index `uq_mv_statistics_summary__key` and in exchange does not block readers during the refresh. Only the owner may refresh a materialized view, so the procedure runs with the rights of the owner and may be called by the application.

## The function of the next revision

Spaced repetition in ILP follows the SM-2 variant used by Anki. Every revision record holds an interval in days and an ease factor, and every answer receives one of four ratings that the system derives from correctness, time and corrections. `core.next_revision(interval, ease, rating)` returns the new pair.

| Rating | Meaning | New interval | New ease |
|---|---|---|---|
| `error` | The answer was wrong | 1 day | Minus 0.20 |
| `slow_and_changed` | Correct, but slow or corrected | Multiplied by 1.2 | Minus 0.15 |
| `moderate` | Correct, at a normal pace | Multiplied by the ease | Unchanged |
| `fast` | Correct and fast | Multiplied by the ease and by 1.3 | Plus 0.15 |

The ease never falls below 1.30. After a correct answer the interval grows by at least one day, because a one-day interval multiplied by 1.2 would otherwise round back to one day and the task would never move on. The function refuses an unknown rating and impossible input instead of returning a guess. It is declared immutable: the result depends only on the arguments.

For an interval of 10 days and an ease of 2.50 the four ratings give 1, 12, 25 and 33 days.

The calculation is in the database so that the application, a future batch job and a check written in SQL all use the same numbers.

## The trigger on a change of level

The level of a learner on each of four scales is stored in `core.scale_level`, and the history of its changes in `core.level_change`. The history feeds the progress chart and the congratulation on reaching a level, so a change without a record would be a visible error.

The trigger `trg_scale_level__log_level_change` fires after an update of the current level and inserts the record: the previous level, the new one and the moment. It does not fire when the first level is set on a scale, since there is no previous level and nothing changed, nor when the same value is written again.

The history also says who made the change, the system or a user, and a trigger cannot see who pressed a button. The application therefore states it for the transaction with `SET LOCAL ilp.changed_by = 'user'`; without this setting the change is attributed to the system. A wrong value is rejected by the check constraint of the history table.

## The rule that an approved exercise has a scale

An exercise may train several scales, so its scales are rows of `core.exercise_scale`, and an approved exercise must have at least one. A check constraint sees only its own row and cannot look into another table. The rule is therefore kept by the function `core.check_approved_exercise_has_scale` and two constraint triggers that call it.

`trg_exercise__approved_has_scale` judges an exercise that is added as approved, whose status is written as approved or whose number is changed while it is approved: the check remembers a number, and a new number is judged again. `trg_exercise_scale__approved_has_scale` judges the exercise that lost a scale: its link was removed or moved to another exercise. Both are deferred to the end of the transaction, so the status and the scales may be written in any order, and the only scale of an exercise may be replaced by another in one transaction. The refusal has SQLSTATE 23514 (`check_violation`), the one a check constraint gives, and carries the name of the trigger and the number of the exercise.

Two transactions can each keep the rule and break it together: each takes away one of the two scales of an approved exercise. The function therefore locks the row of the exercise before it judges it, so the second transaction waits for the first and sees what the first has left. This works in a `READ COMMITTED` transaction, the one the application writes in. A `REPEATABLE READ` or `SERIALIZABLE` transaction keeps the data as it was at its start and would not see what the first has left, so the function refuses to judge in it, with SQLSTATE 0A000. The application writes every column of a row it saves, the status too, so saving an approved exercise in such a transaction is refused as well, and so is taking a scale away from a draft. An exercise removed together with its scales is not judged in any transaction.

Two things get past the rule: `TRUNCATE` on `core.exercise_scale` and switching the triggers off. `TRUNCATE` needs a right that only the administration role `ilp_admin` and the migration account `ilp_owner`, which owns the tables, have. A trigger can be switched off only by the owner of the table, `ilp_owner`, or by the administrator of the server. The roles of the application, `ilp_read` and `ilp_write`, can do neither.

## The procedure of erasure

`core.erase_personal_data(request)` executes one confirmed request from `core.erasure_request`: a single learning link or the whole account. What it erases, what it retains and for how long is described in [personal-data.md](personal-data.md). Three properties matter here.

It refuses anything but a confirmed request, so data cannot be erased by calling it with an arbitrary number. It contains no commit and therefore runs inside the transaction of the caller: if any step fails, nothing is erased and the request stays confirmed. And it runs with the rights of its owner, because the writing role is not allowed to update statistics events, while an erasure has to detach them from the private topics of the user. The search path of the procedure is fixed and every name in it is written with its schema, which is the standard precaution for a procedure with the rights of its owner.

When a whole account is erased, the procedure also deletes the sessions of the user from `core.spring_session`, where the user is named by the number of the account. The session tables have no foreign key to a user, so nothing else would remove them before they expire.

## The clean-up of retained materials

`core.purge_retained_materials()` deletes the materials of erased owners whose retention period is over; their exercises, the issues of their tasks, answers and revision records go with them through the foreign keys. It is meant to be called once a day by the application. The partial index `ix_material__retained_until` keeps this call cheap however many materials the system has.

## Who may use what

| Object | `ilp_read` | `ilp_write` | `ilp_admin` |
|---|---|---|---|
| `v_revision_queue`, `v_material_expiring`, `v_answer_outside_breaks`, `mv_statistics_summary` | Read | Read | All |
| `v_app_user_masked`, `v_note_masked` | Read | — (reads the tables themselves) | All |
| `next_revision` | Execute | Execute | Execute |
| `erase_personal_data`, `purge_retained_materials`, `refresh_statistics_summary` | — | Execute | Execute |

## How the objects were checked

Each object was tested on a database with test data, every test inside a transaction that was rolled back afterwards; the tests of the rule of the scales commit their transactions, because the rule judges at the end of a transaction, and remove what they added.

| Object | What was checked |
|---|---|
| Revision queue | A deferred record, an archived exercise and a closed link are left out; a closed link with access stays until the last day and leaves the queue the day after |
| Masked views | The reading role sees masked values and is refused when it reads the columns directly |
| Function of the next revision | The four ratings from the same input give 1, 12, 25 and 33 days; the ease stops at 1.30; an unknown rating is refused |
| Trigger of the level | A change by the system and a change by a user are recorded with the right author; the first level and an unchanged value add nothing |
| Rule of the scales | An approval with its scales in one transaction passes whatever is written first; an approval without a scale and the removal of the last scale are refused at the end of the transaction, and the only scale is replaced by another in one transaction; of two transactions at once that each take away one of two scales, the second waits and is refused; a `REPEATABLE READ` or `SERIALIZABLE` transaction that approves an exercise or takes a scale away is refused, and one that removes an exercise with its scales is not. Tests do this on every run of the checks: `ExerciseScaleTablesIT`, `ExerciseScaleIT` |
| Erasure | An unconfirmed request is refused; one link is erased while the others stay; a learner with a private topic and a teacher with open links and nested folders are erased, although a plain `DELETE` fails for both; a failure injected at the last step leaves every row in place |
| Retention | Without a choice the material is kept seven days; with 0 it is erased at once; with 90 and 365 it is kept that long; 366 is refused; after the period the clean-up removes the material and the answers, and the levels remain |
| Summary | A new event appears after the refresh; the reading role may read and may not refresh |
| Answers outside the breaks | An answer at the first moment of a break and one within it are left out, one at its last moment is shown; after the end of a closed link the answers are left out and come back when the link goes on; both roles may read the view. A test does this on every run of the checks: `GroupTablesIT` |
