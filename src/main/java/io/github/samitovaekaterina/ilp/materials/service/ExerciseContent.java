package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import java.util.List;
import java.util.Map;

/** What parsing kept of an exercise flagged as type_not_recognized; the shared part may be null. */
public record ExerciseContent(Map<String, Object> sharedBody, List<TaskRow> tasks) {

    public ExerciseContent {
        tasks = List.copyOf(tasks);
    }
}
