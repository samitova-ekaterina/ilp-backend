package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.materials.service.LibraryMaterial;
import io.swagger.v3.oas.annotations.media.Schema;

/** A material in a row of the list of its owner. */
public record MaterialSummaryResponse(
        @Schema(description = "The short value that stands for the material in addresses.")
        String id,

        String name,

        @Schema(
                types = {"string", "null"},
                description = "Null for a material without a level.")
        String level,

        @Schema(description = "One of the words processing, parsed, text_not_extracted and not_parsed.")
        String status,

        @Schema(
                types = {"string", "null"},
                description = "While the status is processing, one of the words queued and parsing, otherwise null.")
        String state,

        @Schema(
                types = {"string", "null"},
                description =
                        "Null unless the status is not_parsed and the last parsing run ended timed_out or failed, "
                                + "then that word.")
        String outcome,

        @Schema(description = "The exercises of the last completed parsing run, the excluded ones too.")
        long exerciseCount,

        @Schema(
                description = "The pending flags of the last completed parsing run, except those of exercises that are "
                        + "excluded or have no type.")
        long pendingFlagCount,

        @Schema(description = "The exercises of the last completed parsing run that are approved and not excluded.")
        long approvedExerciseCount,

        @Schema(description = "False while the material is processed or has an approved exercise, excluded ones too.")
        boolean canDelete) {

    static MaterialSummaryResponse from(LibraryMaterial material) {
        return new MaterialSummaryResponse(
                material.id(),
                material.name(),
                material.level(),
                material.status(),
                material.state(),
                material.outcome(),
                material.exerciseCount(),
                material.pendingFlagCount(),
                material.approvedExerciseCount(),
                material.canDelete());
    }
}
