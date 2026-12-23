package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.ExerciseDependency;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** The dependencies between exercises in the database. */
public interface ExerciseDependencyRepository extends Repository<ExerciseDependency, Long> {

    ExerciseDependency save(ExerciseDependency dependency);

    Optional<ExerciseDependency> findById(Long id);
}
