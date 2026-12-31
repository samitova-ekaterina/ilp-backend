package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.materials.model.ExerciseRow;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import io.github.samitovaekaterina.ilp.materials.service.ExerciseContent;
import io.github.samitovaekaterina.ilp.materials.service.FlaggedPlace;
import io.github.samitovaekaterina.ilp.materials.service.PlaceAction;
import io.github.samitovaekaterina.ilp.materials.service.PlacesToCheck;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;

/** The flagged places of a material in the answer to its owner. */
public record FlaggedPlacesResponse(
        @Schema(description = ParsingCheckController.PENDING_FLAG_COUNT)
        long pendingFlagCount,

        @Schema(description = ParsingCheckController.READY_EXERCISE_COUNT)
        long readyExerciseCount,

        @Schema(
                description =
                        "The places in the order of the document, checked ones too, so there may be more than pendingFlagCount.")
        List<Place> places) {

    static FlaggedPlacesResponse from(PlacesToCheck toCheck) {
        return new FlaggedPlacesResponse(
                toCheck.pendingFlagCount(),
                toCheck.readyExerciseCount(),
                toCheck.places().stream().map(Place::from).toList());
    }

    /** A flagged place with all that its author needs to check it. */
    @Schema(name = "FlaggedPlace")
    public record Place(
            @Schema(description = "The short value that stands for the flag in addresses.")
            String id,

            @Schema(description = "The permanent name of the reason, such as key_not_matched.")
            String reason,

            @Schema(description = "True for a place its author confirmed or corrected.")
            boolean checked,

            @Schema(description = "What the author can do here now, from the words confirm, correct and exclude.")
            List<String> actions,

            @Schema(description = "The page of the task, or of the exercise when the flag is on the whole exercise.")
            int page,

            @Schema(
                    types = {"string", "null"},
                    description = "The id of a part of the task body, or null when the flag is on no single part.")
            String placeInTask,

            @Schema(
                    types = {"string", "null"},
                    description = "What parsing could not use here or what a correction replaced, or null when neither "
                            + "is kept.")
            String originalValue,

            FlaggedExercise exercise,

            @Schema(
                    types = {"object", "null"},
                    description = "Null when the flag is on the whole exercise.")
            CheckedTask task,

            @Schema(
                    types = {"object", "null"},
                    description =
                            "Null unless the flag is on the whole exercise and its reason is type_not_recognized.")
            Content content) {

        static Place from(FlaggedPlace place) {
            return new Place(
                    place.flag().publicCode(),
                    place.flag().reason(),
                    place.checked(),
                    place.actions().stream().map(PlaceAction::getWord).toList(),
                    place.page(),
                    place.flag().placeInTask(),
                    place.flag().originalValue(),
                    FlaggedExercise.from(place.exercise()),
                    place.task() == null ? null : CheckedTask.from(place.task()),
                    place.content() == null ? null : Content.from(place.content()));
        }
    }

    /** The exercise of a flagged place. */
    @Schema(name = "FlaggedPlaceExercise")
    public record FlaggedExercise(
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

            @Schema(description = "One of the words draft and approved.")
            String status,

            @Schema(description = "False for an exercise without a type.")
            boolean hasType) {

        static FlaggedExercise from(ExerciseRow exercise) {
            return new FlaggedExercise(
                    exercise.publicCode(),
                    exercise.number(),
                    exercise.title(),
                    exercise.instruction(),
                    exercise.status().getWord(),
                    exercise.type() != null);
        }
    }

    /** A task as parsing kept it. */
    @Schema(name = "FlaggedPlaceTask")
    public record CheckedTask(
            @Schema(description = "The number of the task in its exercise, from 1.")
            int number,

            String text,

            @Schema(
                    description =
                            "The task body as it is saved, with an empty key in a part whose answer is not found.")
            Map<String, Object> body) {

        static CheckedTask from(TaskRow task) {
            return new CheckedTask(task.number(), task.text(), task.body());
        }
    }

    /** All that parsing kept of an exercise flagged as type_not_recognized. */
    @Schema(name = "FlaggedPlaceContent")
    public record Content(
            @Schema(
                    types = {"object", "null"},
                    description = "What all tasks share, such as a word bank, or null when they share nothing.")
            Map<String, Object> sharedBody,

            List<CheckedTask> tasks) {

        static Content from(ExerciseContent content) {
            return new Content(
                    content.sharedBody(),
                    content.tasks().stream().map(CheckedTask::from).toList());
        }
    }
}
