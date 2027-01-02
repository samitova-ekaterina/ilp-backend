package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseRow;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseRepository;
import io.github.samitovaekaterina.ilp.materials.repository.TaskRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Gives one exercise with everything in it, for its author to check. */
@Service
public class WholeExercises {

    private final ExerciseRepository exercises;

    private final TaskRepository tasks;

    public WholeExercises(ExerciseRepository exercises, TaskRepository tasks) {
        this.exercises = exercises;
        this.tasks = tasks;
    }

    /**
     * Gives an exercise of the user in any state, all from one snapshot of the database. Refuses one of another user,
     * of an archived material and of an earlier run as a missing one.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public WholeExercise ownExercise(Long userId, String publicCode) {
        ExerciseRow row = Optional.ofNullable(publicCode)
                .filter(RandomCodes::isPublicCode)
                .flatMap(code -> exercises.findOwnRow(code, userId))
                .orElseThrow(() -> new RefusalException(ErrorCode.EXERCISE_NOT_FOUND));
        return new WholeExercise(
                row, exercises.findSharedBody(row.rowId()).sharedBody(), tasks.findOfExercise(row.rowId()));
    }
}
