package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseRow;
import io.github.samitovaekaterina.ilp.materials.model.SharedBodyRow;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The exercises in the database. */
public interface ExerciseRepository extends Repository<Exercise, Long> {

    // An exercise e that can be approved: a draft with a type, not excluded, without a place to check.
    String READY_TO_APPROVE = "e.status = io.github.samitovaekaterina.ilp.materials.model.ExerciseStatus.DRAFT"
            + " AND e.exerciseTypeId IS NOT NULL AND e.excludedAt IS NULL AND NOT " + FlagRepository.HAS_A_PLACE;

    // The order of exercises e in the document. On a page those whose tasks begin on it go first, from top to bottom.
    String PLACE_IN_THE_DOCUMENT = """
            e.sourcePage,
                (SELECT t.sourcePage FROM Task t WHERE t.exercise = e ORDER BY t.numberInExercise LIMIT 1) NULLS LAST,
                (SELECT t.positionOnPage FROM Task t WHERE t.exercise = e ORDER BY t.numberInExercise LIMIT 1),
                e.id
            """;

    String IN_DOCUMENT_ORDER = " ORDER BY " + PLACE_IN_THE_DOCUMENT;

    // An exercise e of a run u of a material m that a learner may see. Only the shown run counts, as for the author.
    String SEEN_BY_LEARNERS = "e.status = io.github.samitovaekaterina.ilp.materials.model.ExerciseStatus.APPROVED"
            + " AND e.excludedAt IS NULL AND e.archivedAt IS NULL AND m.archivedAt IS NULL AND m.processingStatus ="
            + " io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus.PARSED AND u.id = "
            + MaterialRepository.SHOWN_RUN;

    // The run of an exercise e is the one that a parsed material m of the user shows; an archived one shows nothing.
    String IN_AN_OWN_MATERIAL = " JOIN e.parsingRun u JOIN u.material m WHERE m.ownerUserId = :ownerUserId"
            + " AND m.archivedAt IS NULL AND m.processingStatus ="
            + " io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus.PARSED AND u.id = "
            + MaterialRepository.SHOWN_RUN;

    String ROW = "SELECT new io.github.samitovaekaterina.ilp.materials.model.ExerciseRow(e.id, e.publicCode,"
            + " e.heading.number, e.heading.title, NULLIF(e.heading.instruction, ''), e.sourcePage, e.status,"
            + " CASE WHEN e.excludedAt IS NULL THEN false ELSE true END, y.code, " + FlagRepository.PLACES_OF_EXERCISE
            + ") FROM Exercise e LEFT JOIN ExerciseType y ON y.id = e.exerciseTypeId";

    Exercise save(Exercise exercise);

    Optional<Exercise> findById(Long id);

    @Query("SELECT COUNT(e) FROM Exercise e WHERE e.parsingRun.id = :runId AND " + READY_TO_APPROVE)
    long countReadyToApprove(@Param("runId") Long runId);

    @Query(ROW + " WHERE e.parsingRun.id = :runId" + IN_DOCUMENT_ORDER)
    List<ExerciseRow> findInDocumentOrder(@Param("runId") Long runId);

    @Query("SELECT new io.github.samitovaekaterina.ilp.materials.model.SharedBodyRow(e.id, e.sharedBody)"
            + " FROM Exercise e WHERE e.parsingRun.id = :runId AND e.excludedAt IS NULL AND "
            + FlagRepository.HAS_NO_KNOWN_TYPE)
    List<SharedBodyRow> findSharedBodiesOfNoKnownType(@Param("runId") Long runId);

    @Query(ROW + IN_AN_OWN_MATERIAL + " AND e.publicCode = :publicCode")
    Optional<ExerciseRow> findOwnRow(@Param("publicCode") String publicCode, @Param("ownerUserId") Long ownerUserId);

    @Query("SELECT new io.github.samitovaekaterina.ilp.materials.model.SharedBodyRow(e.id, e.sharedBody)"
            + " FROM Exercise e WHERE e.id = :id")
    SharedBodyRow findSharedBody(@Param("id") Long id);

    // Only the number of the material: the exercise itself is read later, under the lock of that row.
    @Query("SELECT m.id FROM Exercise e" + IN_AN_OWN_MATERIAL + " AND e.publicCode = :publicCode")
    Optional<Long> findOwnMaterialId(@Param("publicCode") String publicCode, @Param("ownerUserId") Long ownerUserId);

    @Query("SELECT e FROM Exercise e" + IN_AN_OWN_MATERIAL + " AND e.publicCode = :publicCode")
    Optional<Exercise> findOwn(@Param("publicCode") String publicCode, @Param("ownerUserId") Long ownerUserId);

    @Query("SELECT e FROM Exercise e WHERE e.parsingRun.id = :runId AND " + READY_TO_APPROVE + " ORDER BY e.id")
    List<Exercise> findReadyToApprove(@Param("runId") Long runId);
}
