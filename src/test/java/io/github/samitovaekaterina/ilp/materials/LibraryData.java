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

    /** Writes a run of parsing. The outcome is a word of the database, or null for a run that still goes. */
    public void run(long materialId, Instant startedAt, String outcome) {
        owner.update(
                "INSERT INTO core.parsing_run (material_id, started_at, finished_at, outcome, pages_without_text)"
                        + " VALUES (?, ?, ?, ?, CASE WHEN ? = 'completed' THEN '{}'::integer[] END)",
                materialId,
                Timestamp.from(startedAt),
                outcome == null ? null : Timestamp.from(startedAt.plusSeconds(5)),
                outcome,
                outcome);
    }

    public void archive(long materialId) {
        owner.update("UPDATE core.material SET archived_at = uploaded_at WHERE id = ?", materialId);
    }
}
