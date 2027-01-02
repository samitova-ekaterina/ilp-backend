package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseRepository;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import java.time.Clock;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Takes exercises out of a material and returns them. */
@Service
public class ExerciseExclusion {

    private final MaterialRepository materials;

    private final ExerciseRepository exercises;

    private final Clock clock;

    public ExerciseExclusion(MaterialRepository materials, ExerciseRepository exercises, Clock clock) {
        this.materials = materials;
        this.exercises = exercises;
        this.clock = clock;
    }

    /**
     * Excludes an exercise of the user in any status, under the lock of its material. Keeps the first moment when the
     * exercise is excluded already. Refuses an exercise of another user as a missing one.
     */
    @Transactional
    public void exclude(Long userId, String publicCode) {
        Exercise exercise = lockedOwn(userId, publicCode);
        if (exercise.getExcludedAt() == null) {
            exercise.exclude(clock.instant());
        }
    }

    /**
     * Returns an excluded exercise of the user with its earlier status, under the lock of its material. Changes nothing
     * in one that is not excluded. Refuses an exercise of another user as a missing one.
     */
    @Transactional
    public void restore(Long userId, String publicCode) {
        lockedOwn(userId, publicCode).restore();
    }

    private Exercise lockedOwn(Long userId, String publicCode) {
        Long materialId = Optional.ofNullable(publicCode)
                .filter(RandomCodes::isPublicCode)
                .flatMap(code -> exercises.findOwnMaterialId(code, userId))
                .orElseThrow(ExerciseExclusion::notFound);
        materials.lockById(materialId).orElseThrow(ExerciseExclusion::notFound);
        // Read after the lock: an object read before it would keep the state from before the wait.
        return exercises.findOwn(publicCode, userId).orElseThrow(ExerciseExclusion::notFound);
    }

    private static RefusalException notFound() {
        return new RefusalException(ErrorCode.EXERCISE_NOT_FOUND);
    }
}
