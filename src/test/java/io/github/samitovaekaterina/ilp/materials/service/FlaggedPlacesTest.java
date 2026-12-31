package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.TestLibrary.CODE;
import static io.github.samitovaekaterina.ilp.materials.TestLibrary.OWNER;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.materials.model.ExerciseRow;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseStatus;
import io.github.samitovaekaterina.ilp.materials.model.FlagRow;
import io.github.samitovaekaterina.ilp.materials.model.FlagStatus;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import io.github.samitovaekaterina.ilp.materials.model.SharedBodyRow;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FlaggedPlacesTest {

    private static final Map<String, Object> TWO_PARTS =
            Map.of("parts", List.of(Map.of("id", "g2"), Map.of("id", "g10")));

    private final TestParsingCheck check = new TestParsingCheck();

    @BeforeEach
    void putAParsedMaterial() {
        check.material(ProcessingStatus.PARSED, 2, 3, 0, true);
        check.ready = 1;
    }

    @Test
    void theNumbersAreThoseOfTheMaterialAndNotOfTheList() {
        assertThat(places()).isEqualTo(new PlacesToCheck(3, 1, List.of()));
    }

    // The numbers of the rows go against the order everywhere it does not depend on them.
    @Test
    void inAnExerciseThePlacesFollowItsTasksAndThePartsOfTheirBodies() {
        check.exercises.add(exercise(5, "gap_bank"));
        check.exercises.add(exercise(4, "gap_bank"));
        check.taskRows.add(new TaskRow(4L, 1, "a", Map.of(), 9));
        check.taskRows.add(new TaskRow(5L, 1, "b", TWO_PARTS, 3));
        check.taskRows.add(new TaskRow(5L, 2, "c", TWO_PARTS, 4));
        check.flagsOnTasks.add(onTask(10, 4, 1, "g1"));
        check.flagsOnTasks.add(onTask(11, 5, 2, "g2"));
        check.flagsOnTasks.add(onTask(13, 5, 1, null));
        check.flagsOnTasks.add(onTask(12, 5, 1, "gone"));
        check.flagsOnTasks.add(onTask(14, 5, 1, "g10"));
        check.flagsOnTasks.add(onTask(15, 5, 1, "g2"));
        check.flagsOnExercises.add(onExercise(17, 5, "text_in_image"));
        check.flagsOnExercises.add(onExercise(16, 5, "text_in_image"));

        List<FlaggedPlace> places = places().places();

        assertThat(places)
                .extracting(place -> place.flag().rowId())
                .containsExactly(16L, 17L, 15L, 14L, 12L, 13L, 11L, 10L);
        assertThat(places).extracting(FlaggedPlace::page).containsExactly(2, 2, 3, 3, 3, 3, 4, 9);
        assertThat(places.getLast().exercise().rowId()).isEqualTo(4);
        assertThat(places.getFirst().task()).isNull();
        assertThat(places.get(6).task().text()).isEqualTo("c");
    }

    // A part of a composite body may be anything the document gave, so the order must not depend on its shape.
    @Test
    void aBodyWithoutReadablePartsKeepsTheOrderOfTheFlags() {
        check.exercises.add(exercise(5, "composite"));
        check.taskRows.add(new TaskRow(5L, 1, "a", Map.of("parts", List.of("text", Map.of("id", 7))), 3));
        check.flagsOnTasks.add(onTask(12, 5, 1, "7"));
        check.flagsOnTasks.add(onTask(11, 5, 1, "g1"));

        assertThat(places().places()).extracting(place -> place.flag().rowId()).containsExactly(11L, 12L);
    }

    @Test
    void theContentIsGivenOnlyToThePlaceOnAnExerciseThatSaysItsTypeIsNotRecognised() {
        TaskRow task = new TaskRow(5L, 1, "a", TWO_PARTS, 3);
        check.exercises.add(exercise(5, null));
        check.exercises.add(exercise(6, null));
        check.taskRows.add(task);
        check.sharedBodies.add(new SharedBodyRow(5L, Map.of("bank", List.of("boots"))));
        check.sharedBodies.add(new SharedBodyRow(6L, null));
        check.flagsOnExercises.add(onExercise(11, 5, "type_not_recognized"));
        check.flagsOnExercises.add(onExercise(12, 5, "reported_as_wrong"));
        check.flagsOnExercises.add(onExercise(13, 6, "type_not_recognized"));
        check.flagsOnTasks.add(
                new FlagRow(14L, "CCCCCCCCCC", 5L, 1, null, "type_not_recognized", FlagStatus.PENDING, null));

        List<FlaggedPlace> places = places().places();

        assertThat(places)
                .extracting(FlaggedPlace::content)
                .containsExactly(
                        new ExerciseContent(Map.of("bank", List.of("boots")), List.of(task)),
                        null,
                        null,
                        new ExerciseContent(null, List.of()));
        assertThat(places).allSatisfy(place -> assertThat(place.actions()).containsExactly(PlaceAction.EXCLUDE));
        assertThat(places.getFirst().content().tasks()).isUnmodifiable();
    }

    @Test
    void theActionsAreThoseOfTheFlagAndTheExercise() {
        check.exercises.add(exercise(5, "gap_bank"));
        check.taskRows.add(new TaskRow(5L, 1, "a", TWO_PARTS, 3));
        check.flagsOnExercises.add(onExercise(11, 5, "text_in_image"));
        check.flagsOnTasks.add(onTask(12, 5, 1, "g2"));
        check.flagsOnTasks.add(
                new FlagRow(13L, "CCCCCCCCCC", 5L, 1, "g10", "multiple_answers", FlagStatus.CONFIRMED, null));

        List<FlaggedPlace> places = places().places();

        assertThat(places)
                .extracting(FlaggedPlace::actions)
                .containsExactly(
                        List.of(PlaceAction.CONFIRM, PlaceAction.EXCLUDE),
                        List.of(PlaceAction.CONFIRM, PlaceAction.CORRECT, PlaceAction.EXCLUDE),
                        List.of(PlaceAction.CORRECT, PlaceAction.EXCLUDE));
        assertThat(places).extracting(FlaggedPlace::checked).containsExactly(false, false, true);
    }

    @Test
    void theExercisesAreThoseOfTheRunAsTheyAreRead() {
        check.exercises.add(exercise(5, "gap_bank"));
        check.exercises.add(exercise(4, null));

        assertThat(check.exercises().ownExercises(OWNER, CODE)).isEqualTo(check.exercises);
    }

    private PlacesToCheck places() {
        return check.places().ownPlaces(OWNER, CODE);
    }

    private static ExerciseRow exercise(long rowId, String type) {
        return new ExerciseRow(rowId, "EEEEEEEEEE", "1", null, null, 2, ExerciseStatus.DRAFT, false, type, 0);
    }

    private static FlagRow onExercise(long rowId, long exercise, String reason) {
        return new FlagRow(rowId, "FFFFFFFFFF", exercise, null, null, reason, FlagStatus.PENDING, null);
    }

    private static FlagRow onTask(long rowId, long exercise, int task, String place) {
        return new FlagRow(rowId, "TTTTTTTTTT", exercise, task, place, "multiple_answers", FlagStatus.PENDING, null);
    }
}
