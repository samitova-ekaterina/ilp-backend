package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The exercises in the database. */
public interface ExerciseRepository extends Repository<Exercise, Long> {

    // An exercise e that can be approved: a draft with a type, not excluded, without a place to check.
    String READY_TO_APPROVE = "e.status = io.github.samitovaekaterina.ilp.materials.model.ExerciseStatus.DRAFT"
            + " AND e.exerciseTypeId IS NOT NULL AND e.excludedAt IS NULL AND NOT " + FlagRepository.HAS_A_PLACE;

    Exercise save(Exercise exercise);

    Optional<Exercise> findById(Long id);

    @Query("SELECT COUNT(e) FROM Exercise e WHERE e.parsingRun.id = :runId AND " + READY_TO_APPROVE)
    long countReadyToApprove(@Param("runId") Long runId);
}
