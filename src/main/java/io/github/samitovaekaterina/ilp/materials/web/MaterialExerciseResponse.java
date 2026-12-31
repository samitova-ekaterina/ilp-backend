package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.materials.model.ExerciseRow;
import io.swagger.v3.oas.annotations.media.Schema;

/** An exercise of a material in the answer to its owner. */
public record MaterialExerciseResponse(
        @Schema(description = "The short value that stands for the exercise in addresses.")
        String id,

        @Schema(
                types = {"string", "null"},
                description = "The number of the exercise in the document, or null when it has none.")
        String number,

        @Schema(
                types = {"string", "null"},
                description = "Null for an exercise without a title.")
        String title,

        @Schema(
                types = {"string", "null"},
                description = "Null when the document gives no instruction.")
        String instruction,

        @Schema(description = "The page of the document where the exercise begins.")
        int page,

        @Schema(description = "One of the words draft and approved.")
        String status,

        boolean excluded,

        @Schema(
                types = {"string", "null"},
                description = "The code of the type, such as gap_bank, or null when parsing did not recognise it.")
        String type,

        @Schema(
                description =
                        "The pending flags on the exercise and its tasks, or zero when it is excluded or has no type.")
        long pendingFlagCount) {

    static MaterialExerciseResponse from(ExerciseRow exercise) {
        return new MaterialExerciseResponse(
                exercise.publicCode(),
                exercise.number(),
                exercise.title(),
                exercise.instruction(),
                exercise.page(),
                exercise.status().getWord(),
                exercise.excluded(),
                exercise.type(),
                exercise.placesToCheck());
    }
}
