package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.ExerciseRow;
import io.github.samitovaekaterina.ilp.materials.model.FlagRow;
import io.github.samitovaekaterina.ilp.materials.model.FlagStatus;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import java.util.List;

/** A flagged place with its actions; a flag on the whole exercise has no task. */
public record FlaggedPlace(
        FlagRow flag, ExerciseRow exercise, TaskRow task, List<PlaceAction> actions, ExerciseContent content) {

    public int page() {
        return task == null ? exercise.page() : task.page();
    }

    public boolean checked() {
        return flag.status() != FlagStatus.PENDING;
    }
}
