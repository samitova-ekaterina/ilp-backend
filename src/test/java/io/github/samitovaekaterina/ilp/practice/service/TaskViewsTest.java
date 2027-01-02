package io.github.samitovaekaterina.ilp.practice.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.materials.service.StudyTask;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TaskViewsTest {

    private static final Map<String, Object> BANK =
            Map.of("bank", List.of(Map.of("id", "w1", "text", "scarf"), Map.of("id", "w2", "text", "boots")));

    private static final Map<String, Object> EXAMPLE =
            Map.of("id", "g1", "key", List.of("scarf", "a scarf"), "position", 10, "isExample", true);

    private static final Map<String, Object> GAP =
            Map.of("id", "g2", "key", List.of("secret", "hidden"), "position", 24, "isExample", false);

    @Test
    void theViewHoldsTheTaskWithItsExerciseAndTheWholeBank() {
        ShownTask shown = TaskViews.of(task(BANK, EXAMPLE, GAP));

        assertThat(shown)
                .isEqualTo(new ShownTask(
                        "K7WQM2XR23",
                        "gap_bank",
                        "Complete the sentences.",
                        List.of(new BankWord("w1", "scarf"), new BankWord("w2", "boots")),
                        3,
                        "I wear a ___ and ___.",
                        List.of(new ShownPart("g1", 10, "scarf"), new ShownPart("g2", 24, null))));
    }

    @Test
    void aPartWithoutItsPlaceInTheTextIsShownWithoutIt() {
        Map<String, Object> withoutAPlace = Map.of("id", "g1", "key", List.of("secret"), "isExample", false);

        assertThat(TaskViews.of(task(BANK, withoutAPlace)).parts()).containsExactly(new ShownPart("g1", null, null));
    }

    // JSON may write a whole number as 10.0. A number cut to a whole one of a usual size would point elsewhere.
    @Test
    void aPlaceIsShownExactlyOrNotAtAll() {
        assertThat(placeShownFor(new BigDecimal("10.0"))).isEqualTo(10);
        assertThat(placeShownFor(0L)).isZero();
        for (Object position : List.of(4294967301L, new BigDecimal("10.7"), "7")) {
            assertThat(placeShownFor(position)).as("%s", position).isNull();
        }
    }

    // A new field of the body must be added here on purpose before a learner sees it.
    @Test
    void whatTheViewDoesNotKnowStaysBehind() {
        Map<String, Object> withMore =
                Map.of("id", "g1", "key", List.of("secret"), "isExample", false, "givenLetters", "s", "hint", "secret");

        assertThat(TaskViews.of(task(BANK, withMore)).toString()).doesNotContain("secret");
    }

    @Test
    void anExerciseWithoutABankIsShownWithAnEmptyOne() {
        assertThat(TaskViews.of(task(null, GAP)).bank()).isEmpty();
    }

    @Test
    void onlyATaskWithAGapThatIsNoExampleHasSomethingToCheck() {
        assertThat(TaskViews.hasPartsToCheck(Map.of("parts", List.of(EXAMPLE, GAP))))
                .isTrue();
        assertThat(TaskViews.hasPartsToCheck(Map.of("parts", List.of(EXAMPLE)))).isFalse();
        assertThat(TaskViews.hasPartsToCheck(Map.of("parts", List.of()))).isFalse();
        assertThat(TaskViews.hasPartsToCheck(Map.of())).isFalse();
    }

    private static Integer placeShownFor(Object position) {
        Map<String, Object> part =
                Map.of("id", "g1", "key", List.of("secret"), "position", position, "isExample", false);
        return TaskViews.of(task(BANK, part)).parts().getFirst().position();
    }

    @SafeVarargs
    private static StudyTask task(Map<String, Object> sharedBody, Map<String, Object>... parts) {
        return new StudyTask(
                7L,
                1000L,
                "K7WQM2XR23",
                "gap_bank",
                "Complete the sentences.",
                sharedBody,
                3,
                "I wear a ___ and ___.",
                Map.of("parts", List.of(parts)));
    }
}
