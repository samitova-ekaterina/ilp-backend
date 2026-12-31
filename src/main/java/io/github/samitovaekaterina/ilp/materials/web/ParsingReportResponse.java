package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.materials.model.ReasonCount;
import io.github.samitovaekaterina.ilp.materials.model.TaskNumbers;
import io.github.samitovaekaterina.ilp.materials.service.ParsingReport;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** The report of parsing in the answer to the owner of the material. */
public record ParsingReportResponse(
        String id,
        String name,

        @Schema(description = "The tasks of the last completed parsing run, without those of excluded exercises.")
        Tasks tasks,

        @Schema(description = "The reasons that have pending flags, whose numbers add up to pendingFlagCount.")
        List<Reason> reasons,

        @Schema(description = "The numbers of the pages where parsing found no text.")
        List<Integer> pagesWithoutText,

        @Schema(description = ParsingCheckController.PENDING_FLAG_COUNT)
        long pendingFlagCount,

        @Schema(description = ParsingCheckController.READY_EXERCISE_COUNT)
        long readyExerciseCount,

        @Schema(description = "The exercises of the last completed parsing run, the excluded ones too.")
        long exerciseCount,

        @Schema(description = "The exercises of the last completed parsing run that are approved and not excluded.")
        long approvedExerciseCount,

        @Schema(description = "False while an exercise of the material is approved, excluded ones too.")
        boolean canDelete) {

    static ParsingReportResponse from(ParsingReport report) {
        return new ParsingReportResponse(
                report.id(),
                report.name(),
                Tasks.from(report.tasks()),
                report.reasons().stream().map(Reason::from).toList(),
                report.pagesWithoutText(),
                report.pendingFlagCount(),
                report.readyExerciseCount(),
                report.exerciseCount(),
                report.approvedExerciseCount(),
                report.canDelete());
    }

    /** The tasks by what parsing made of them; the last three numbers add up to the first. */
    @Schema(name = "ParsingReportTasks")
    public record Tasks(
            long total,

            @Schema(
                    description =
                            "The tasks of exercises with a type that have no pending flag on them or on the exercise.")
            long recognized,

            @Schema(
                    description =
                            "The tasks of exercises with a type that have a pending flag on them or on the exercise.")
            long flagged,

            @Schema(description = "The tasks of exercises without a type.")
            long notParsed) {

        static Tasks from(TaskNumbers numbers) {
            return new Tasks(
                    numbers.total(),
                    numbers.total() - numbers.flagged() - numbers.notParsed(),
                    numbers.flagged(),
                    numbers.notParsed());
        }
    }

    /** A reason of flags with the number of the pending ones. */
    @Schema(name = "ParsingReportReason")
    public record Reason(
            @Schema(description = "The permanent name of the reason, such as key_not_matched.")
            String reason,

            long pendingFlagCount) {

        static Reason from(ReasonCount count) {
            return new Reason(count.reason(), count.count());
        }
    }
}
