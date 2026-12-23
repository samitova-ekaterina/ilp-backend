package io.github.samitovaekaterina.ilp.reference.repository;

import io.github.samitovaekaterina.ilp.reference.model.ExerciseType;
import java.util.List;
import org.springframework.data.repository.Repository;

/** The types of exercises in the database. */
public interface ExerciseTypeRepository extends Repository<ExerciseType, Long> {

    List<ExerciseType> findAll();
}
