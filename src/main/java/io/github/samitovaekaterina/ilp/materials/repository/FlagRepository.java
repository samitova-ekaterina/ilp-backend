package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.Flag;
import io.github.samitovaekaterina.ilp.materials.model.FlagRow;
import io.github.samitovaekaterina.ilp.materials.model.ReasonCount;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The flags on parsed materials in the database. */
public interface FlagRepository extends Repository<Flag, Long> {

    // A place to check: a pending flag f of an exercise e that has a type and is not excluded, whoever placed the flag.
    String PLACE_TO_CHECK = """
            f.status = io.github.samitovaekaterina.ilp.materials.model.FlagStatus.PENDING
                AND e.exerciseTypeId IS NOT NULL AND e.excludedAt IS NULL
            """;

    // The places of a run, whose number follows the text. The two kinds are counted apart: so the indexes work.
    String PLACES_ON_EXERCISES = " FROM Flag f JOIN f.exercise e WHERE " + PLACE_TO_CHECK + " AND e.parsingRun.id = ";

    String PLACES_ON_TASKS =
            " FROM Flag f JOIN f.task t JOIN t.exercise e WHERE " + PLACE_TO_CHECK + " AND e.parsingRun.id = ";

    // An exercise e that has a place to check, on itself or on a task of it.
    String HAS_A_PLACE = "(EXISTS (SELECT 1 FROM Flag f WHERE f.exercise = e AND " + PLACE_TO_CHECK
            + ") OR EXISTS (SELECT 1 FROM Flag f WHERE f.task.exercise = e AND " + PLACE_TO_CHECK + "))";

    // How many places to check an exercise e has, on itself and on its tasks.
    String PLACES_OF_EXERCISE = "((SELECT COUNT(f) FROM Flag f WHERE f.exercise = e AND " + PLACE_TO_CHECK
            + ") + (SELECT COUNT(f) FROM Flag f WHERE f.task.exercise = e AND " + PLACE_TO_CHECK + "))";

    String TYPE_NOT_RECOGNIZED = "type_not_recognized";

    String KEY_NOT_MATCHED = "key_not_matched";

    // What the answers of the API call the reason above on a whole exercise: the key has an answer that no task took.
    String KEY_ANSWER_EXTRA = "key_answer_extra";

    String PLACED_BY_THE_AUTHOR = "enter_manually";

    // An exercise e whose type parsing did not recognise, as its flag says.
    String HAS_NO_KNOWN_TYPE = "EXISTS (SELECT 1 FROM Flag n JOIN FlagReason r ON r.id = n.flagReasonId"
            + " WHERE n.exercise = e AND r.code = '" + TYPE_NOT_RECOGNIZED + "')";

    // The flags f of a run on places its author checks or has checked. An answer the author corrected without a flag
    // leaves a closed flag of the author: it keeps the old value and is no place.
    String SHOWN = " JOIN FlagReason r ON r.id = f.flagReasonId WHERE e.parsingRun.id = :runId AND e.excludedAt IS NULL"
            + " AND NOT (f.placedByUserId IS NOT NULL"
            + " AND f.status = io.github.samitovaekaterina.ilp.materials.model.FlagStatus.CORRECTED)";

    // A flag f with its exercise e, whether it stands on the exercise or on a task of it.
    String WITH_ITS_EXERCISE =
            " FROM Flag f LEFT JOIN f.task t JOIN Exercise e ON e.id = COALESCE(f.exercise.id, t.exercise.id)";

    Flag save(Flag flag);

    /** Gives those of the codes that stand at a flag already. */
    @Query("SELECT f.publicCode FROM Flag f WHERE f.publicCode IN :publicCodes")
    List<String> findTaken(@Param("publicCodes") Collection<String> publicCodes);

    Optional<Flag> findById(Long id);

    // The run is read once for every kind of flags and not once for every reason.
    @Query("SELECT new io.github.samitovaekaterina.ilp.materials.model.ReasonCount(c.reason, COUNT(c.reason))"
            + " FROM (SELECT r.id AS reasonId, CASE WHEN p.onExercise = 1 AND r.code = '" + KEY_NOT_MATCHED
            + "' THEN '" + KEY_ANSWER_EXTRA + "' ELSE r.code END AS reason"
            + " FROM (SELECT f.flagReasonId AS reasonId, 1 AS onExercise" + PLACES_ON_EXERCISES + ":runId"
            + " UNION ALL SELECT f.flagReasonId AS reasonId, 0 AS onExercise" + PLACES_ON_TASKS + ":runId) p"
            + " JOIN FlagReason r ON r.id = p.reasonId) c"
            + " GROUP BY c.reasonId, c.reason ORDER BY c.reasonId, c.reason DESC")
    List<ReasonCount> countPlacesByReason(@Param("runId") Long runId);

    @Query("SELECT new io.github.samitovaekaterina.ilp.materials.model.FlagRow(f.id, f.publicCode, e.id,"
            + " CAST(NULL AS Integer), f.placeInTask, CASE WHEN r.code = '" + KEY_NOT_MATCHED + "' THEN '"
            + KEY_ANSWER_EXTRA + "' ELSE r.code END, f.status, f.originalValue)"
            + " FROM Flag f JOIN f.exercise e" + SHOWN)
    List<FlagRow> findShownOnExercises(@Param("runId") Long runId);

    @Query("SELECT new io.github.samitovaekaterina.ilp.materials.model.FlagRow(f.id, f.publicCode, e.id,"
            + " t.numberInExercise, f.placeInTask, r.code, f.status, f.originalValue)"
            + " FROM Flag f JOIN f.task t JOIN t.exercise e" + SHOWN)
    List<FlagRow> findShownOnTasks(@Param("runId") Long runId);

    // Only the number of the material: the flag itself is read later, under the lock of that row.
    @Query("SELECT m.id" + WITH_ITS_EXERCISE + ExerciseRepository.IN_AN_OWN_MATERIAL
            + " AND f.publicCode = :publicCode")
    Optional<Long> findOwnMaterialId(@Param("publicCode") String publicCode, @Param("ownerUserId") Long ownerUserId);

    @Query("SELECT f" + WITH_ITS_EXERCISE + ExerciseRepository.IN_AN_OWN_MATERIAL + " AND f.publicCode = :publicCode")
    Optional<Flag> findOwn(@Param("publicCode") String publicCode, @Param("ownerUserId") Long ownerUserId);

    @Query("SELECT f FROM Flag f WHERE f.task.id = :taskId ORDER BY f.id")
    List<Flag> findOnTask(@Param("taskId") Long taskId);
}
