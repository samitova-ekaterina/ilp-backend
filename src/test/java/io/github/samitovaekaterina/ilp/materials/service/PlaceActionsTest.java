package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.service.PlaceAction.CONFIRM;
import static io.github.samitovaekaterina.ilp.materials.service.PlaceAction.CORRECT;
import static io.github.samitovaekaterina.ilp.materials.service.PlaceAction.EXCLUDE;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.materials.model.ExerciseStatus;
import io.github.samitovaekaterina.ilp.materials.model.FlagStatus;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

class PlaceActionsTest {

    // All eleven reasons of the list in the database.
    private static final List<String> OTHER_REASONS = List.of(
            "example_instead_of_answer",
            "multiple_answers",
            "text_in_image",
            "no_text_layer",
            "depends_on_previous",
            "enter_manually",
            "reported_as_wrong",
            "bank_word_repeated",
            "support_not_found");

    private static final List<String> ALL_REASONS = Stream.concat(
                    OTHER_REASONS.stream(), Stream.of("key_not_matched", "type_not_recognized"))
            .toList();

    @ParameterizedTest
    @MethodSource("everyReasonWithEveryStatusOfTheExercise")
    void aPlaceOfAnExerciseWithATypeIsConfirmedAndOnATaskCorrected(String reason, ExerciseStatus exercise) {
        assertThat(actions(reason, true, FlagStatus.PENDING, true, exercise))
                .containsExactly(CONFIRM, CORRECT, EXCLUDE);
        assertThat(actions(reason, false, FlagStatus.PENDING, true, exercise)).containsExactly(CONFIRM, EXCLUDE);
        for (FlagStatus checked : List.of(FlagStatus.CONFIRMED, FlagStatus.CORRECTED)) {
            assertThat(actions(reason, true, checked, true, exercise)).containsExactly(CORRECT, EXCLUDE);
            assertThat(actions(reason, false, checked, true, exercise)).containsExactly(EXCLUDE);
        }
    }

    static Stream<Arguments> everyReasonWithEveryStatusOfTheExercise() {
        return OTHER_REASONS.stream()
                .flatMap(reason -> Stream.of(ExerciseStatus.values()).map(exercise -> Arguments.of(reason, exercise)));
    }

    // The task has no answer in the key, so there is nothing to confirm.
    @ParameterizedTest
    @EnumSource
    void aTaskWhoseAnswerWasNotMatchedIsNeverConfirmed(ExerciseStatus exercise) {
        for (FlagStatus status : FlagStatus.values()) {
            assertThat(actions("key_not_matched", true, status, true, exercise)).containsExactly(CORRECT, EXCLUDE);
        }
    }

    // On an exercise it says that an answer of the key is left over: every task has an answer all the same.
    @ParameterizedTest
    @EnumSource
    void anExtraAnswerOfTheKeyIsConfirmedUnderEitherNameOfItsReason(ExerciseStatus exercise) {
        for (String reason : List.of("key_not_matched", "key_answer_extra")) {
            assertThat(actions(reason, false, FlagStatus.PENDING, true, exercise))
                    .containsExactly(CONFIRM, EXCLUDE);
            assertThat(actions(reason, false, FlagStatus.CONFIRMED, true, exercise))
                    .containsExactly(EXCLUDE);
        }
    }

    @ParameterizedTest
    @EnumSource
    void anExerciseWithoutATypeCanOnlyBeExcludedWhateverTheReason(ExerciseStatus exercise) {
        for (FlagStatus status : FlagStatus.values()) {
            for (boolean onTask : new boolean[] {true, false}) {
                for (String reason : ALL_REASONS) {
                    assertThat(actions(reason, onTask, status, false, exercise)).containsExactly(EXCLUDE);
                }
                assertThat(actions("type_not_recognized", onTask, status, true, exercise))
                        .containsExactly(EXCLUDE);
            }
        }
    }

    private static List<PlaceAction> actions(
            String reason, boolean onTask, FlagStatus status, boolean hasType, ExerciseStatus exercise) {
        return PlaceActions.of(new PlaceState(reason, onTask, status, hasType, exercise));
    }
}
