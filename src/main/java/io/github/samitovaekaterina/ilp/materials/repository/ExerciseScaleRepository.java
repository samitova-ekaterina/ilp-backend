package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.ExerciseScale;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** The scales of exercises in the database. */
public interface ExerciseScaleRepository extends Repository<ExerciseScale, ExerciseScale.Key> {

    ExerciseScale save(ExerciseScale link);

    Optional<ExerciseScale> findById(ExerciseScale.Key id);

    List<ExerciseScale> findByIdExerciseIdIn(Collection<Long> exerciseIds);
}
