package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.Flag;
import java.util.Optional;
import org.springframework.data.repository.Repository;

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

    Flag save(Flag flag);

    Optional<Flag> findById(Long id);
}
