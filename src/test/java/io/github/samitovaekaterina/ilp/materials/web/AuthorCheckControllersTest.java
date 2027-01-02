package io.github.samitovaekaterina.ilp.materials.web;

import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.BANK;
import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.EXERCISE;
import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.OWNER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseRow;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseStatus;
import io.github.samitovaekaterina.ilp.materials.model.Flag;
import io.github.samitovaekaterina.ilp.materials.model.FlagStatus;
import io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck;
import io.github.samitovaekaterina.ilp.materials.web.AnswerCorrectionRequest.Part;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

class AuthorCheckControllersTest {

    private static final Authentication ANNA =
            new SignedInUser(OWNER, "anna@example.com", Set.of(Role.LEARNER)).toAuthentication();

    private final TestAuthorCheck check = new TestAuthorCheck(bodyWith("boots", false));

    @Test
    void anExerciseIsAnsweredWithEveryFieldOfItsRowAndItsTasks() {
        check.row = new ExerciseRow(
                2L, EXERCISE, "2B", "Shoes", "Fill in.", 4, ExerciseStatus.APPROVED, true, "gap_bank", 3);

        assertThat(exercises().ownExercise(EXERCISE, ANNA))
                .isEqualTo(new WholeExerciseResponse(
                        EXERCISE,
                        "2B",
                        "Shoes",
                        "Fill in.",
                        4,
                        "approved",
                        true,
                        "gap_bank",
                        3,
                        BANK,
                        List.of(new ExerciseTaskResponse(1, "She wears ___ and ___.", 5, bodyWith("boots", false)))));
    }

    @Test
    void aCorrectedTaskIsAnsweredAsItIsNow() {
        AnswerCorrectionRequest request = new AnswerCorrectionRequest(List.of(new Part("g1", List.of("scarf"), true)));

        assertThat(exercises().correct(EXERCISE, 1, request, ANNA))
                .isEqualTo(new ExerciseTaskResponse(1, "She wears ___ and ___.", 5, bodyWith("scarf", true)));
    }

    @Test
    void aFormWithoutPartsOrWithAnEmptyPlaceIsRefusedAsInput() {
        assertThat(faults(new AnswerCorrectionRequest(null))).containsExactly(new Violation("parts", "missing"));
        assertThat(faults(new AnswerCorrectionRequest(Arrays.asList((Part) null))))
                .containsExactly(new Violation("parts[0]", "missing"));
    }

    @Test
    void anExerciseIsExcludedAndReturned() {
        exercises().exclude(EXERCISE, ANNA);
        assertThat(check.exercise.getExcludedAt()).isEqualTo(TestAuthorCheck.NOW);

        exercises().restore(EXERCISE, ANNA);
        assertThat(check.exercise.getExcludedAt()).isNull();
    }

    @Test
    void aPlaceIsConfirmed() {
        Flag flag = check.flagOnTask("multiple_answers", "g1", null);

        new FlagController(check.confirmation()).confirm(flag.getPublicCode(), ANNA);

        assertThat(flag.getStatus()).isEqualTo(FlagStatus.CONFIRMED);
    }

    private ExerciseController exercises() {
        return new ExerciseController(check.wholeExercises(), check.correction(), check.exclusion());
    }

    private List<Violation> faults(AnswerCorrectionRequest request) {
        ExerciseController controller = exercises();
        return catchThrowableOfType(InvalidInputException.class, () -> controller.correct(EXERCISE, 1, request, ANNA))
                .getViolations();
    }

    private static Map<String, Object> bodyWith(String answer, boolean isExample) {
        return Map.of("parts", List.of(Map.of("id", "g1", "key", List.of(answer), "isExample", isExample)));
    }
}
