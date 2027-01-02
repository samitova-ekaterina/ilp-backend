package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

/** A task of an exercise in the answer to its owner. */
public record ExerciseTaskResponse(
        @Schema(description = "The number of the task in its exercise, from one up.")
        int number,

        @Schema(description = "The text of the task as the document gives it.")
        String text,

        @Schema(description = "The page of the document where the task stands.")
        int page,

        @Schema(description = "The parts of the task with their answers, in the form of the exercise type.")
        Map<String, Object> body) {

    static ExerciseTaskResponse from(TaskRow task) {
        return new ExerciseTaskResponse(task.number(), task.text(), task.page(), task.body());
    }
}
