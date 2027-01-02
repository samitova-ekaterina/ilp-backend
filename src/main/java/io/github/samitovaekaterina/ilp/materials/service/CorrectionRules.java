package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import io.github.samitovaekaterina.ilp.materials.model.Task;
import io.github.samitovaekaterina.ilp.materials.repository.FlagRepository;
import io.github.samitovaekaterina.ilp.reference.service.ExerciseTypeInfo;
import io.github.samitovaekaterina.ilp.reference.service.ExerciseTypeService;
import io.github.samitovaekaterina.ilp.reference.service.FlagReasonService;
import java.util.List;
import org.springframework.stereotype.Component;

/** Finds the rule by which the answers of an exercise are corrected: each type of exercises has its own. */
@Component
class CorrectionRules {

    private final ExerciseTypeService types;

    private final FlagReasonService reasons;

    private final BankAnswerRule bankAnswers;

    CorrectionRules(ExerciseTypeService types, FlagReasonService reasons, BankAnswerRule bankAnswers) {
        this.types = types;
        this.reasons = reasons;
        this.bankAnswers = bankAnswers;
    }

    /** Gives the corrected body of a task. Refuses an exercise without a type or of a type that has no rule yet. */
    CorrectedBody corrected(Task task, List<PartCorrection> parts) {
        Exercise exercise = task.getExercise();
        if (exercise.getExerciseTypeId() == null) {
            throw new RefusalException(ErrorCode.EXERCISE_NOT_CORRECTABLE);
        }
        ExerciseTypeInfo type = types.typeOf(exercise.getExerciseTypeId());
        if (!BankAnswerRule.TYPE.equals(type.code())) {
            throw new RefusalException(ErrorCode.EXERCISE_NOT_CORRECTABLE);
        }
        return bankAnswers.corrected(task.getBody(), exercise.getSharedBody(), type.bodySchema(), parts);
    }

    /** Gives the reason of a flag that the author places with a correction. */
    Long reasonOfTheAuthor() {
        return reasons.idOf(FlagRepository.PLACED_BY_THE_AUTHOR);
    }
}
