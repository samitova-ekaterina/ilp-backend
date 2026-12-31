package io.github.samitovaekaterina.ilp.reference.repository;

import io.github.samitovaekaterina.ilp.reference.model.ExerciseTypeScale;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** The scales that the types of exercises give, in the database. */
public interface ExerciseTypeScaleRepository extends Repository<ExerciseTypeScale, ExerciseTypeScale.Key> {

    // The scales come in the same reading: one query for the whole table, however many types it has.
    @Query("SELECT t FROM ExerciseTypeScale t JOIN FETCH t.scale")
    List<ExerciseTypeScale> findAllWithScales();
}
