package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** The exercises in the database. */
public interface ExerciseRepository extends Repository<Exercise, Long> {

    Exercise save(Exercise exercise);

    Optional<Exercise> findById(Long id);
}
