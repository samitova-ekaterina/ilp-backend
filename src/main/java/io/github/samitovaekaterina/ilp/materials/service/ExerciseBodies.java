package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import io.github.samitovaekaterina.ilp.reference.service.BodySection;
import io.github.samitovaekaterina.ilp.reference.service.BodyValidator;
import io.github.samitovaekaterina.ilp.reference.service.ExerciseTypeInfo;
import io.github.samitovaekaterina.ilp.reference.service.InvalidBodyException;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Checks everything an exercise keeps as JSON against the schema of its type. */
@Component
class ExerciseBodies {

    private final BodyValidator validator;

    ExerciseBodies(BodyValidator validator) {
        this.validator = validator;
    }

    /**
     * Tells whether an exercise has tasks, and its shared part and every task fit the schema. The schema also judges a
     * missing shared part.
     */
    boolean fit(Exercise exercise, List<TaskRow> tasks, ExerciseTypeInfo type) {
        // A task is what a learner answers: without one the exercise would open empty.
        if (tasks.isEmpty()) {
            return false;
        }
        try {
            Map<String, Object> shared = exercise.getSharedBody();
            // The schema itself tells whether a missing part is a fault: some types only may have a bank.
            if (shared != null || sharesAPart(type)) {
                validator.check(type.bodySchema(), BodySection.SHARED_BODY, shared == null ? Map.of() : shared);
            }
            tasks.forEach(task -> validator.check(type.bodySchema(), BodySection.BODY, task.body()));
            return true;
        } catch (InvalidBodyException e) {
            return false;
        }
    }

    private static boolean sharesAPart(ExerciseTypeInfo type) {
        return type.bodySchema().get("properties") instanceof Map<?, ?> sections
                && sections.containsKey(BodySection.SHARED_BODY.getWord());
    }
}
