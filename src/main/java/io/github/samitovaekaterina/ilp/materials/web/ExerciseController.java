package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.materials.service.AnswerCorrection;
import io.github.samitovaekaterina.ilp.materials.service.ExerciseExclusion;
import io.github.samitovaekaterina.ilp.materials.service.WholeExercises;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** What the signed-in user reads and corrects in one exercise of an own material. */
@RestController
@Tag(name = "Parsing check")
@RequestMapping("/api/v1/exercises/{id}")
public class ExerciseController {

    static final String EXERCISE = "The id of the exercise, as the list of exercises gives it.";

    private final WholeExercises exercises;

    private final AnswerCorrection correction;

    private final ExerciseExclusion exclusion;

    public ExerciseController(WholeExercises exercises, AnswerCorrection correction, ExerciseExclusion exclusion) {
        this.exercises = exercises;
        this.correction = correction;
        this.exclusion = exclusion;
    }

    @GetMapping
    @ApiResponse(responseCode = "200", description = "The exercise with all its tasks and their answers.")
    @Refuses({ErrorCode.EXERCISE_NOT_FOUND})
    @Operation(
            summary = "Show one exercise",
            description =
                    "Returns an exercise in any state, approved and excluded ones too. Only exercises of the last "
                            + "completed parsing run are found, in the user's own materials that are not archived.")
    public WholeExerciseResponse ownExercise(
            @Parameter(description = EXERCISE) @PathVariable String id, Authentication authentication) {
        return WholeExerciseResponse.from(
                exercises.ownExercise(SignedInUser.from(authentication).id(), id));
    }

    // Only the parts that are sent change, so the method is PATCH.
    @PatchMapping(path = "/tasks/{taskNumber}", produces = MediaType.APPLICATION_JSON_VALUE)
    @ApiResponse(responseCode = "200", description = "The task as it is after the correction.")
    @Refuses({ErrorCode.BAD_REQUEST, ErrorCode.EXERCISE_NOT_FOUND, ErrorCode.EXERCISE_NOT_CORRECTABLE})
    @Operation(
            summary = "Correct the answers of a task",
            description =
                    "Changes only the parts that are sent. A flag on a changed part is closed as corrected. A flag "
                            + "on the whole task is closed when every part has an answer. An approved exercise can be "
                            + "corrected too. Only gap fills with a word bank have such a correction.")
    public ExerciseTaskResponse correct(
            @Parameter(description = EXERCISE) @PathVariable String id,
            @Parameter(description = "The number of the task in the exercise.") @PathVariable int taskNumber,
            @RequestBody AnswerCorrectionRequest body,
            Authentication authentication) {
        return ExerciseTaskResponse.from(
                correction.correct(SignedInUser.from(authentication).id(), id, taskNumber, body.corrections()));
    }

    // A mark of the exercise, set and taken away: so PUT and DELETE of one address, and a repeat does no harm.
    @PutMapping("/exclusion")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The exercise is excluded.")
    @Refuses({ErrorCode.EXERCISE_NOT_FOUND})
    @Operation(
            summary = "Exclude an exercise",
            description = "Takes an exercise out of its material, an approved one too. Its flags are not counted any "
                    + "more, and its status stays. When the exercise is excluded already, nothing changes and the "
                    + "answer is the same.")
    public void exclude(@Parameter(description = EXERCISE) @PathVariable String id, Authentication authentication) {
        exclusion.exclude(SignedInUser.from(authentication).id(), id);
    }

    @DeleteMapping("/exclusion")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The exercise is in its material.")
    @Refuses({ErrorCode.EXERCISE_NOT_FOUND})
    @Operation(
            summary = "Return an excluded exercise",
            description = "Returns an exercise to its material with the status and the flags it had. When the exercise "
                    + "is not excluded, nothing changes and the answer is the same.")
    public void restore(@Parameter(description = EXERCISE) @PathVariable String id, Authentication authentication) {
        exclusion.restore(SignedInUser.from(authentication).id(), id);
    }
}
