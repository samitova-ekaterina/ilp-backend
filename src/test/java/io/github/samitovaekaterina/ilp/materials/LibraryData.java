package io.github.samitovaekaterina.ilp.materials;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Materials and the runs of their parsing, written to the database of a test past the application: no request can bring
 * a material into most of these states yet. The rows go away with the user who owns them, and no file is stored.
 */
public final class LibraryData {

    private final RandomCodes codes = new RandomCodes(new SecureRandom());

    private final JdbcTemplate owner;

    /** The connection is the one of the owner of the database: the account of the application writes no runs so. */
    public LibraryData(JdbcTemplate owner) {
        this.owner = owner;
    }

    /**
     * Writes a material for the learners of its owner, in English, and gives the number of its row. The level is the
     * name of one, or null for a material without a level; the status is a word of the database.
     */
    public long material(Long ownerId, String name, String level, String status, Instant uploadedAt) {
        return owner.queryForObject(
                "INSERT INTO core.material (owner_user_id, name, file_location, file_size_bytes, page_count,"
                        + " has_text_layer, cefr_level_id, study_language_id, processing_status, uploaded_at,"
                        + " rights_confirmed_at, public_code) VALUES (?, ?, ?, 2048, 7, true,"
                        + " (SELECT id FROM core.cefr_level WHERE name = ?),"
                        + " (SELECT id FROM core.language WHERE code = 'en'), ?, ?, ?, ?) RETURNING id",
                Long.class,
                ownerId,
                name,
                "materials/not-stored-" + codes.publicCode() + ".pdf",
                level,
                status,
                Timestamp.from(uploadedAt),
                Timestamp.from(uploadedAt),
                codes.publicCode());
    }

    public String codeOf(long materialId) {
        return owner.queryForObject("SELECT public_code FROM core.material WHERE id = ?", String.class, materialId);
    }

    /**
     * Writes a run of parsing and gives the number of its row. The outcome is a word of the database, or null for a run
     * that still goes.
     */
    public long run(long materialId, Instant startedAt, String outcome) {
        return owner.queryForObject(
                "INSERT INTO core.parsing_run (material_id, started_at, finished_at, outcome, pages_without_text)"
                        + " VALUES (?, ?, ?, ?, CASE WHEN ? = 'completed' THEN '{}'::integer[] END) RETURNING id",
                Long.class,
                materialId,
                Timestamp.from(startedAt),
                outcome == null ? null : Timestamp.from(startedAt.plusSeconds(5)),
                outcome,
                outcome);
    }

    /** Moves the end of a run that has an outcome. */
    public void endRun(long runId, Instant finishedAt) {
        owner.update("UPDATE core.parsing_run SET finished_at = ? WHERE id = ?", Timestamp.from(finishedAt), runId);
    }

    /** Names the pages of a completed run where parsing found no text. */
    public void pagesWithoutText(long runId, Integer... pages) {
        owner.update("UPDATE core.parsing_run SET pages_without_text = ? WHERE id = ?", pages, runId);
    }

    /** Gives a material another language than English, one that is open for materials. An own course has one language. */
    public void inLanguage(long materialId, String code) {
        owner.update(
                "UPDATE core.material SET study_language_id = (SELECT l.id FROM core.language l WHERE l.code = ?"
                        + " AND EXISTS (SELECT 1 FROM core.recognition_word w WHERE w.language_id = l.id)) WHERE id = ?",
                code,
                materialId);
    }

    /** Moves a material into a new course of its owner: such a material is for the owner alone. */
    public void placeInAnOwnCourse(long materialId) {
        owner.update(
                "WITH new_course AS (INSERT INTO core.course (name, owner_user_id, created_at)"
                        + " SELECT 'English', owner_user_id, uploaded_at FROM core.material WHERE id = ? RETURNING id)"
                        + " UPDATE core.material SET course_id = (SELECT id FROM new_course) WHERE id = ?",
                materialId,
                materialId);
    }

    /**
     * Writes the open learning link of the owner of a material with the course the material is in, begun when the
     * material was uploaded, and gives the number of its row.
     */
    public long selfDirectedLink(long materialId) {
        return owner.queryForObject(
                "INSERT INTO core.learning_link (link_kind, learner_user_id, course_id, study_language_id, started_at,"
                        + " level_decision_mode, adaptation_decision_mode, queue_decision_mode, public_code)"
                        + " SELECT 'self_directed', owner_user_id, course_id, study_language_id, uploaded_at,"
                        + " 'system', 'system', 'system', ? FROM core.material WHERE id = ? RETURNING id",
                Long.class,
                codes.publicCode(),
                materialId);
    }

    /**
     * Writes an exercise of a run with the scale of grammar and gives the number of its row. The status is a word of
     * the database. The scale is written by the same statement, as the database refuses an approved exercise without
     * one when the statement ends.
     */
    public long exercise(long runId, String status) {
        return owner.queryForObject(
                "WITH written AS (INSERT INTO core.exercise (parsing_run_id, status, instruction_text, source_page,"
                        + " public_code) VALUES (?, ?, 'Fill in the gaps.', 1, ?) RETURNING id),"
                        + " scaled AS (INSERT INTO core.exercise_scale (exercise_id, scale_id)"
                        + " SELECT id, (SELECT id FROM core.scale WHERE code = 'grammar') FROM written)"
                        + " SELECT id FROM written",
                Long.class,
                runId,
                status,
                codes.publicCode());
    }

    /** Takes the scales of a draft away: parsing writes none, they come with the approval. */
    public void withoutScales(long exerciseId) {
        owner.update("DELETE FROM core.exercise_scale WHERE exercise_id = ?", exerciseId);
    }

    /** Gives an exercise a type of the catalogue: without this call its type is the one parsing did not recognise. */
    public void giveType(long exerciseId, String code) {
        owner.update(
                "UPDATE core.exercise SET exercise_type_id = (SELECT id FROM core.exercise_type WHERE code = ?)"
                        + " WHERE id = ?",
                code,
                exerciseId);
    }

    /** Writes an exercise of a run whose type is a gap with a word bank and gives the number of its row. */
    public long typedExercise(long runId, String status) {
        long exercise = exercise(runId, status);
        giveType(exercise, "gap_bank");
        return exercise;
    }

    /** Excludes an exercise at the moment its run began: an approved one stays approved. */
    public void exclude(long exerciseId) {
        owner.update(
                "UPDATE core.exercise e SET excluded_at = r.started_at FROM core.parsing_run r"
                        + " WHERE r.id = e.parsing_run_id AND e.id = ?",
                exerciseId);
    }

    /** Writes the next task of an exercise and gives the number of its row. */
    public long task(long exerciseId) {
        return owner.queryForObject(
                "INSERT INTO core.task (exercise_id, number_in_exercise, task_text, body, source_page,"
                        + " position_on_page) SELECT ?, count(*) + 1, 'She ___ to school.', '{}'::jsonb, 1,"
                        + " count(*) + 1 FROM core.task WHERE exercise_id = ? RETURNING id",
                Long.class,
                exerciseId,
                exerciseId);
    }

    /** Writes the next task of an exercise at a place of the document and gives the number of its row. */
    public long task(long exerciseId, String text, String body, int page, int position) {
        long task = task(exerciseId);
        owner.update(
                "UPDATE core.task SET task_text = ?, body = ?::jsonb, source_page = ?, position_on_page = ? WHERE id = ?",
                text,
                body,
                page,
                position,
                task);
        return task;
    }

    /** Writes what the document gives above the tasks of an exercise. The number and the title may be null. */
    public void head(long exerciseId, int page, String number, String title, String instruction) {
        owner.update(
                "UPDATE core.exercise SET source_page = ?, number_in_document = ?, title = ?, instruction_text = ?"
                        + " WHERE id = ?",
                page,
                number,
                title,
                instruction,
                exerciseId);
    }

    /** Writes what all tasks of an exercise share, as the text of a JSON object. */
    public void share(long exerciseId, String sharedBody) {
        owner.update("UPDATE core.exercise SET shared_body = ?::jsonb WHERE id = ?", sharedBody, exerciseId);
    }

    public String codeOfExercise(long exerciseId) {
        return owner.queryForObject("SELECT public_code FROM core.exercise WHERE id = ?", String.class, exerciseId);
    }

    public String codeOfFlag(long flagId) {
        return owner.queryForObject("SELECT public_code FROM core.flag WHERE id = ?", String.class, flagId);
    }

    /** Writes a flag of parsing on an exercise. The status is a word of the database. */
    public void flagOnExercise(long exerciseId, String status) {
        flag("exercise_id", exerciseId, status);
    }

    /** Writes a flag of parsing on a task. The status is a word of the database. */
    public void flagOnTask(long taskId, String status) {
        flag("task_id", taskId, status);
    }

    /** Writes a flag with every detail on an exercise and gives the number of its row. */
    public long flagOnExercise(long exerciseId, Details details) {
        return flag("exercise_id", exerciseId, details);
    }

    /** Writes a flag with every detail on a task and gives the number of its row. */
    public long flagOnTask(long taskId, Details details) {
        return flag("task_id", taskId, details);
    }

    // A flag that is no longer pending was closed an hour after it was placed.
    private long flag(String column, long target, Details details) {
        return owner.queryForObject(
                "INSERT INTO core.flag (" + column + ", flag_reason_id, status, place_in_task, original_value,"
                        + " placed_by_user_id, placed_at, closed_at, public_code)"
                        + " SELECT ?, r.id, d.status, ?, ?, ?, d.placed_at,"
                        + " CASE WHEN d.status <> 'pending' THEN d.placed_at + INTERVAL '1 hour' END, ?"
                        + " FROM core.flag_reason r,"
                        + " (SELECT ? AS status, TIMESTAMPTZ '2026-12-01 10:15:30+00' AS placed_at) d"
                        + " WHERE r.code = ? RETURNING id",
                Long.class,
                target,
                details.place(),
                details.originalValue(),
                details.placedByUserId(),
                codes.publicCode(),
                details.status(),
                details.reason());
    }

    private void flag(String column, long target, String status) {
        owner.update(
                "INSERT INTO core.flag (" + column + ", flag_reason_id, status, placed_at, public_code)"
                        + " VALUES (?, (SELECT min(id) FROM core.flag_reason), ?, TIMESTAMPTZ '2026-12-01 10:15:30+00', ?)",
                target,
                status,
                codes.publicCode());
    }

    /** Puts an exercise away at the moment its run began. */
    public void archiveExercise(long exerciseId) {
        owner.update(
                "UPDATE core.exercise e SET archived_at = r.started_at FROM core.parsing_run r"
                        + " WHERE r.id = e.parsing_run_id AND e.id = ?",
                exerciseId);
    }

    /** Writes an answer to a task, given in a learning link. The result is a word of the database. */
    public void answer(long taskId, long linkId, String result) {
        owner.update(
                "INSERT INTO core.answer (task_id, learning_link_id, content, result, attempt_number,"
                        + " response_time_ms, active_time_ms, answered_at) VALUES (?, ?, '{}'::jsonb, ?, 1, 5000,"
                        + " 5000, TIMESTAMPTZ '2026-12-01 10:15:30+00')",
                taskId,
                linkId,
                result);
    }

    public void archive(long materialId) {
        owner.update("UPDATE core.material SET archived_at = uploaded_at WHERE id = ?", materialId);
    }

    /**
     * What a flag says: the code of its reason and its status as words of the database, the part of the task, the
     * value it keeps and the user who placed it. The last three may be null; no user means parsing.
     */
    public record Details(String reason, String status, String place, String originalValue, Long placedByUserId) {

        public static Details of(String reason, String status) {
            return new Details(reason, status, null, null, null);
        }
    }
}
