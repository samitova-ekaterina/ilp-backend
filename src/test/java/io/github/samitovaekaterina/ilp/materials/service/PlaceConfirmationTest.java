package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.NOW;
import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.OWNER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.model.Flag;
import io.github.samitovaekaterina.ilp.materials.model.FlagStatus;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class PlaceConfirmationTest {

    private final TestAuthorCheck check = new TestAuthorCheck(Map.of("parts", List.of()));

    @Test
    void aPendingPlaceIsClosedAsConfirmedAtTheMomentReadUnderTheLock() {
        Flag flag = check.flagOnTask("multiple_answers", "g1", "boots/shoes");

        check.confirmation().confirm(OWNER, flag.getPublicCode());

        assertThat(flag.getStatus()).isEqualTo(FlagStatus.CONFIRMED);
        assertThat(flag.getClosedAt()).isEqualTo(NOW);
        assertThat(flag.getOriginalValue()).isEqualTo("boots/shoes");
        assertThat(check.steps).containsExactly("number", "lock 1", "flag", "time");
    }

    // The key has an answer too many: every task has its own, so the author may agree.
    @Test
    void anExtraAnswerOfTheKeyOnAnExerciseIsConfirmed() {
        Flag flag = check.flagOnExercise("key_not_matched");

        check.confirmation().confirm(OWNER, flag.getPublicCode());

        assertThat(flag.getStatus()).isEqualTo(FlagStatus.CONFIRMED);
    }

    @Test
    void aPlaceThatIsAlreadyCheckedIsRefusedAndKeepsItsMoment() {
        Flag confirmed = check.flagOnTask("multiple_answers", "g1", null);
        confirmed.confirm(NOW.minusSeconds(60));
        Flag corrected = check.flagOnTask("key_not_matched", "g1", null);
        corrected.correct(null, NOW.minusSeconds(60));

        for (Flag flag : List.of(confirmed, corrected)) {
            assertThat(refusal(OWNER, flag.getPublicCode())).isEqualTo(ErrorCode.FLAG_CLOSED);
            assertThat(flag.getClosedAt()).isEqualTo(NOW.minusSeconds(60));
        }
    }

    @Test
    void aPlaceWithoutTheActionIsRefusedAndStaysPending() {
        Flag withoutAnAnswer = check.flagOnTask("key_not_matched", "g1", null);
        Flag withoutAType = check.flagOnExercise("type_not_recognized");

        for (Flag flag : List.of(withoutAnAnswer, withoutAType)) {
            assertThat(refusal(OWNER, flag.getPublicCode())).isEqualTo(ErrorCode.FLAG_NOT_CONFIRMABLE);
            assertThat(flag.getStatus()).isEqualTo(FlagStatus.PENDING);
        }
    }

    @Test
    void noPlaceOfAnExerciseWithoutATypeIsConfirmed() {
        check.exerciseOf(null, Map.of());
        Flag flag = check.flagOnExercise("text_in_image");

        assertThat(refusal(OWNER, flag.getPublicCode())).isEqualTo(ErrorCode.FLAG_NOT_CONFIRMABLE);
    }

    @Test
    void aPlaceOfAnotherUserAndOneThatHasGoneDuringTheWaitAreMissing() {
        Flag flag = check.flagOnTask("multiple_answers", "g1", null);

        assertThat(refusal(OWNER + 1, flag.getPublicCode())).isEqualTo(ErrorCode.FLAG_NOT_FOUND);
        check.isGoneUnderTheLock = true;
        assertThat(refusal(OWNER, flag.getPublicCode())).isEqualTo(ErrorCode.FLAG_NOT_FOUND);
        assertThat(flag.getStatus()).isEqualTo(FlagStatus.PENDING);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "ffffffffff", "short"})
    void aValueThatCannotBeACodeIsMissingWithoutAQuestionToTheDatabase(String code) {
        assertThat(refusal(OWNER, code)).isEqualTo(ErrorCode.FLAG_NOT_FOUND);
        assertThat(check.steps).isEmpty();
    }

    private ErrorCode refusal(long userId, String code) {
        PlaceConfirmation confirmation = check.confirmation();
        return catchThrowableOfType(RefusalException.class, () -> confirmation.confirm(userId, code))
                .getErrorCode();
    }
}
