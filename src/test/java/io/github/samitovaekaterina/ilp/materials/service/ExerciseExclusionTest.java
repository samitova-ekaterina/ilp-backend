package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.EXERCISE;
import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.NOW;
import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.OWNER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseStatus;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ExerciseExclusionTest {

    private final TestAuthorCheck check = new TestAuthorCheck(Map.of("parts", List.of()));

    @Test
    void anExerciseIsExcludedAtTheMomentReadUnderTheLockAndKeepsItsStatus() {
        check.exercise.approve();

        check.exclusion().exclude(OWNER, EXERCISE);

        assertThat(check.exercise.getExcludedAt()).isEqualTo(NOW);
        assertThat(check.exercise.getStatus()).isEqualTo(ExerciseStatus.APPROVED);
        assertThat(check.steps).containsExactly("number", "lock 1", "exercise", "time");
    }

    @Test
    void aSecondExclusionKeepsTheFirstMoment() {
        check.exclusion().exclude(OWNER, EXERCISE);
        check.clock.advance(Duration.ofMinutes(1));

        check.exclusion().exclude(OWNER, EXERCISE);

        assertThat(check.exercise.getExcludedAt()).isEqualTo(NOW);
    }

    @Test
    void anExerciseIsReturnedAndOneThatIsNotExcludedStays() {
        check.exclusion().exclude(OWNER, EXERCISE);

        check.exclusion().restore(OWNER, EXERCISE);
        assertThat(check.exercise.getExcludedAt()).isNull();

        check.exclusion().restore(OWNER, EXERCISE);
        assertThat(check.exercise.getExcludedAt()).isNull();
        assertThat(check.exercise.getStatus()).isEqualTo(ExerciseStatus.DRAFT);
        assertThat(check.steps).endsWith("number", "lock 1", "exercise");
    }

    @Test
    void anExerciseOfAnotherUserAndOneThatHasGoneDuringTheWaitAreMissing() {
        ExerciseExclusion exclusion = check.exclusion();

        assertMissing(() -> exclusion.exclude(OWNER + 1, EXERCISE));
        assertMissing(() -> exclusion.restore(OWNER + 1, EXERCISE));
        check.isGoneUnderTheLock = true;
        assertMissing(() -> exclusion.exclude(OWNER, EXERCISE));
        assertThat(check.exercise.getExcludedAt()).isNull();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "eeeeeeeeee", "short"})
    void aValueThatCannotBeACodeIsMissingWithoutAQuestionToTheDatabase(String code) {
        ExerciseExclusion exclusion = check.exclusion();

        assertMissing(() -> exclusion.exclude(OWNER, code));
        assertMissing(() -> exclusion.restore(OWNER, code));
        assertThat(check.steps).isEmpty();
    }

    private static void assertMissing(ThrowingCallable action) {
        assertThat(catchThrowableOfType(RefusalException.class, action).getErrorCode())
                .isEqualTo(ErrorCode.EXERCISE_NOT_FOUND);
    }
}
