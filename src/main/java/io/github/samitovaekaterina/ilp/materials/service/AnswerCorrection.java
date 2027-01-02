package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.model.Flag;
import io.github.samitovaekaterina.ilp.materials.model.FlagStatus;
import io.github.samitovaekaterina.ilp.materials.model.Task;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseRepository;
import io.github.samitovaekaterina.ilp.materials.repository.FlagRepository;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import io.github.samitovaekaterina.ilp.materials.repository.TaskRepository;
import io.github.samitovaekaterina.ilp.materials.service.CorrectedBody.ChangedPart;
import java.time.Clock;
import java.time.Instant;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Corrects the answers of tasks and closes the flags of the corrected places. */
@Service
public class AnswerCorrection {

    private final MaterialRepository materials;

    private final ExerciseRepository exercises;

    private final TaskRepository tasks;

    private final FlagRepository flags;

    private final CorrectionRules rules;

    private final RandomCodes randomCodes;

    private final Clock clock;

    public AnswerCorrection(
            MaterialRepository materials,
            ExerciseRepository exercises,
            TaskRepository tasks,
            FlagRepository flags,
            CorrectionRules rules,
            RandomCodes randomCodes,
            Clock clock) {
        this.materials = materials;
        this.exercises = exercises;
        this.tasks = tasks;
        this.flags = flags;
        this.rules = rules;
        this.randomCodes = randomCodes;
        this.clock = clock;
    }

    /**
     * Corrects the answers of a task of the user and gives the task as it is now. Locks the row of its material first.
     * Marks the flags of the changed parts as corrected. Refuses a task of another user as a missing one. Refuses an
     * exercise whose type has no rule of correction. Checks the form of the input before it asks the database.
     */
    @Transactional
    public TaskRow correct(Long userId, String exerciseCode, int taskNumber, List<PartCorrection> parts) {
        BankAnswerRule.checkTheForm(parts);
        Long materialId = Optional.ofNullable(exerciseCode)
                .filter(RandomCodes::isPublicCode)
                .flatMap(code -> exercises.findOwnMaterialId(code, userId))
                .orElseThrow(AnswerCorrection::notFound);
        materials.lockById(materialId).orElseThrow(AnswerCorrection::notFound);
        // Read after the lock: an object read before it would keep the state from before the wait.
        Task task = tasks.findOwn(exerciseCode, taskNumber, userId).orElseThrow(AnswerCorrection::notFound);
        CorrectedBody corrected = rules.corrected(task, parts);
        if (!corrected.changed().isEmpty()) {
            task.correct(corrected.body());
            Instant now = clock.instant();
            List<Flag> onTask = flags.findOnTask(task.getId());
            for (ChangedPart part : corrected.changed()) {
                for (Flag flag : openOn(onTask, part.id())) {
                    flag.correct(part.earlierAnswer(), now);
                }
            }
            List<ChangedPart> withoutAFlag = partsWithoutAFlag(corrected, onTask);
            // Read once for all of them: every other request of this material waits meanwhile.
            Long reasonId = withoutAFlag.isEmpty() ? null : rules.reasonOfTheAuthor();
            Iterator<String> codes = codesFor(withoutAFlag).iterator();
            for (ChangedPart part : withoutAFlag) {
                // Without an earlier answer too: else the next correction would take this one for the document's.
                flags.save(
                        Flag.ofCorrection(task, part.id(), part.earlierAnswer(), reasonId, userId, codes.next(), now));
            }
            if (corrected.isEveryPartAnswered()) {
                // The earlier answer stands at the part: a flag on all of the task has none of its own.
                for (Flag flag : openOn(onTask, null)) {
                    flag.correct(null, now);
                }
            }
        }
        return new TaskRow(
                task.getExercise().getId(),
                task.getNumberInExercise(),
                task.getText(),
                task.getBody(),
                task.getSourcePage());
    }

    private List<String> codesFor(List<ChangedPart> parts) {
        return parts.isEmpty() ? List.of() : randomCodes.free(parts.size(), randomCodes::publicCode, flags::findTaken);
    }

    private static List<ChangedPart> partsWithoutAFlag(CorrectedBody corrected, List<Flag> onTask) {
        return corrected.changed().stream()
                .filter(part -> onTask.stream().noneMatch(flag -> part.id().equals(flag.getPlaceInTask())))
                .toList();
    }

    // The flags that a correction of the place closes, the confirmed ones too; null is the place of all of the task.
    private static List<Flag> openOn(List<Flag> onTask, String place) {
        return onTask.stream()
                .filter(flag -> Objects.equals(place, flag.getPlaceInTask()))
                .filter(flag -> flag.getStatus() != FlagStatus.CORRECTED)
                .toList();
    }

    private static RefusalException notFound() {
        return new RefusalException(ErrorCode.EXERCISE_NOT_FOUND);
    }
}
