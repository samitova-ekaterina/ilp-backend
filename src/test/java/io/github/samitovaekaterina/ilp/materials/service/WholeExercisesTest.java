package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.BANK;
import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.EXERCISE;
import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.OWNER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

class WholeExercisesTest {

    private static final Map<String, Object> BODY = Map.of("parts", List.of());

    private final TestAuthorCheck check = new TestAuthorCheck(BODY);

    @Test
    void anExerciseComesWithWhatItsTasksShareAndWithTheTasks() {
        assertThat(check.wholeExercises().ownExercise(OWNER, EXERCISE))
                .isEqualTo(new WholeExercise(
                        check.row, BANK, List.of(new TaskRow(2L, 1, "She wears ___ and ___.", BODY, 5))));
    }

    // At the usual level each read would see a moment of its own.
    @Test
    void theReadsSeeOneSnapshotOfTheDatabase() throws NoSuchMethodException {
        Transactional reading = WholeExercises.class
                .getMethod("ownExercise", Long.class, String.class)
                .getAnnotation(Transactional.class);

        assertThat(reading.isolation()).isEqualTo(Isolation.REPEATABLE_READ);
        assertThat(reading.readOnly()).isTrue();
    }

    @Test
    void anExerciseOfAnotherUserIsMissing() {
        assertThat(refusal(OWNER + 1, EXERCISE)).isEqualTo(ErrorCode.EXERCISE_NOT_FOUND);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "eeeeeeeeee", "short"})
    void aValueThatCannotBeACodeIsMissingWithoutAQuestionToTheDatabase(String code) {
        assertThat(refusal(OWNER, code)).isEqualTo(ErrorCode.EXERCISE_NOT_FOUND);
        assertThat(check.steps).isEmpty();
    }

    private ErrorCode refusal(long userId, String code) {
        WholeExercises exercises = check.wholeExercises();
        return catchThrowableOfType(RefusalException.class, () -> exercises.ownExercise(userId, code))
                .getErrorCode();
    }
}
