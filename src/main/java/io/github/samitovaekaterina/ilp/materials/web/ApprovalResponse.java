package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.materials.service.ApprovalNumbers;
import io.swagger.v3.oas.annotations.media.Schema;

/** The numbers of a material right after an approval. */
public record ApprovalResponse(
        @Schema(description = "The exercises of the last completed parsing run that are approved and not excluded.")
        long approvedExerciseCount,

        @Schema(description = ParsingCheckController.PENDING_FLAG_COUNT)
        long pendingFlagCount,

        @Schema(description = ParsingCheckController.READY_EXERCISE_COUNT)
        long readyExerciseCount) {

    static ApprovalResponse from(ApprovalNumbers numbers) {
        return new ApprovalResponse(
                numbers.approvedExerciseCount(), numbers.pendingFlagCount(), numbers.readyExerciseCount());
    }
}
