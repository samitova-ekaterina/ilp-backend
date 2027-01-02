package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.json.FrozenJson;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseRow;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import java.util.List;
import java.util.Map;

/** An exercise with all its tasks; the part they share is null when they share nothing. */
public record WholeExercise(ExerciseRow exercise, Map<String, Object> sharedBody, List<TaskRow> tasks) {

    public WholeExercise {
        sharedBody = FrozenJson.copyOf(sharedBody);
        tasks = List.copyOf(tasks);
    }
}
