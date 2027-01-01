package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import io.github.samitovaekaterina.ilp.materials.model.Flag;
import io.github.samitovaekaterina.ilp.materials.model.FlagStatus;
import io.github.samitovaekaterina.ilp.materials.repository.FlagRepository;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import io.github.samitovaekaterina.ilp.reference.service.FlagReasonService;
import java.time.Clock;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Confirms flagged places: the author says that parsing was right there. */
@Service
public class PlaceConfirmation {

    private final MaterialRepository materials;

    private final FlagRepository flags;

    private final FlagReasonService reasons;

    private final Clock clock;

    public PlaceConfirmation(
            MaterialRepository materials, FlagRepository flags, FlagReasonService reasons, Clock clock) {
        this.materials = materials;
        this.flags = flags;
        this.reasons = reasons;
        this.clock = clock;
    }

    /**
     * Confirms a place of the user, under the lock of its material. Refuses a place of another user as a missing one.
     * Refuses a place that is checked already and one that has no such action.
     */
    @Transactional
    public void confirm(Long userId, String publicCode) {
        Long materialId = Optional.ofNullable(publicCode)
                .filter(RandomCodes::isPublicCode)
                .flatMap(code -> flags.findOwnMaterialId(code, userId))
                .orElseThrow(PlaceConfirmation::notFound);
        materials.lockById(materialId).orElseThrow(PlaceConfirmation::notFound);
        // Read after the lock: an object read before it would keep the state from before the wait.
        Flag flag = flags.findOwn(publicCode, userId).orElseThrow(PlaceConfirmation::notFound);
        if (flag.getStatus() != FlagStatus.PENDING) {
            throw new RefusalException(ErrorCode.FLAG_CLOSED);
        }
        if (!PlaceActions.of(stateOf(flag)).contains(PlaceAction.CONFIRM)) {
            throw new RefusalException(ErrorCode.FLAG_NOT_CONFIRMABLE);
        }
        flag.confirm(clock.instant());
    }

    private PlaceState stateOf(Flag flag) {
        boolean onTask = flag.getTask() != null;
        Exercise exercise = onTask ? flag.getTask().getExercise() : flag.getExercise();
        return new PlaceState(
                reasons.codeOf(flag.getFlagReasonId()),
                onTask,
                flag.getStatus(),
                exercise.getExerciseTypeId() != null,
                exercise.getStatus());
    }

    private static RefusalException notFound() {
        return new RefusalException(ErrorCode.FLAG_NOT_FOUND);
    }
}
