package io.github.samitovaekaterina.ilp.reference.service;

import io.github.samitovaekaterina.ilp.reference.repository.ExerciseTypeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The types of exercises, read only. */
@Service
@Transactional(readOnly = true)
public class ExerciseTypeService {

    private final ExerciseTypeRepository types;

    public ExerciseTypeService(ExerciseTypeRepository types) {
        this.types = types;
    }

    /** Gives a type by the number of its row. Expects a number that an exercise holds, so a missing one is a fault. */
    public ExerciseTypeInfo typeOf(Long id) {
        return types.findById(id)
                .map(type -> new ExerciseTypeInfo(type.getCode(), type.getBodySchema()))
                .orElseThrow(() -> new IllegalStateException("The catalogue has no type of exercises " + id));
    }
}
