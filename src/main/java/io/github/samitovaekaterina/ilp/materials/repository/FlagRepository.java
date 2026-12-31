package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.Flag;
import io.github.samitovaekaterina.ilp.materials.model.ReasonCount;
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

    Flag save(Flag flag);

    Optional<Flag> findById(Long id);

    // The run is read once for every kind of flags and not once for every reason.
    @Query("SELECT new io.github.samitovaekaterina.ilp.materials.model.ReasonCount(r.code, COUNT(p.reasonId))"
            + " FROM (SELECT f.flagReasonId AS reasonId" + PLACES_ON_EXERCISES + ":runId"
            + " UNION ALL SELECT f.flagReasonId AS reasonId" + PLACES_ON_TASKS + ":runId) p"
            + " JOIN FlagReason r ON r.id = p.reasonId GROUP BY r.id, r.code ORDER BY r.id")
    List<ReasonCount> countPlacesByReason(@Param("runId") Long runId);
}
