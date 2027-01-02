package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import io.github.samitovaekaterina.ilp.reference.service.ExerciseTypeInfo;
import io.github.samitovaekaterina.ilp.reference.service.ExerciseTypeService;
import io.github.samitovaekaterina.ilp.reference.service.ScaleInfo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** What is asked of exercises before they are approved: whole bodies and at least one scale each. */
@Component
class ApprovalRules {

    private final ExerciseTypeService types;

    private final ExerciseBodies bodies;

    private final ScalesOfExercises scales;

    ApprovalRules(ExerciseTypeService types, ExerciseBodies bodies, ScalesOfExercises scales) {
        this.types = types;
        this.bodies = bodies;
        this.scales = scales;
    }

    /**
     * Gives the scales of exercises of one language. They and the tasks go by the numbers of the rows of exercises. Reads each
     * type once. Refuses them all when one has no tasks or does not fit the schema of its type. Names every such one.
     */
    Map<Long, Set<ScaleInfo>> scalesOf(List<Exercise> exercises, Map<Long, List<TaskRow>> tasks, Long languageId) {
        Map<Long, ExerciseTypeInfo> known = new HashMap<>();
        List<String> damaged = new ArrayList<>();
        for (Exercise exercise : exercises) {
            ExerciseTypeInfo type = known.computeIfAbsent(exercise.getExerciseTypeId(), types::typeOf);
            if (!bodies.fit(exercise, tasksOf(exercise, tasks), type)) {
                damaged.add(exercise.getPublicCode());
            }
        }
        if (!damaged.isEmpty()) {
            throw new RefusalException(ErrorCode.EXERCISE_BODY_INVALID, Map.of("exercises", List.copyOf(damaged)));
        }
        ScalesOfExercises.Catalogue catalogue = scales.ofLanguage(languageId);
        // By the number: all exercises have one hash code, and a map of them compares each with each.
        Map<Long, Set<ScaleInfo>> found = new HashMap<>();
        for (Exercise exercise : exercises) {
            String code = known.get(exercise.getExerciseTypeId()).code();
            found.put(exercise.getId(), catalogue.of(exercise, code, tasksOf(exercise, tasks)));
        }
        return found;
    }

    private static List<TaskRow> tasksOf(Exercise exercise, Map<Long, List<TaskRow>> tasks) {
        return tasks.getOrDefault(exercise.getId(), List.of());
    }
}
