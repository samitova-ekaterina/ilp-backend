package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class CurrentPasswordTest {

    private static final String EMAIL = "anna@example.com";
    private static final String RIGHT = TestRegistration.PASSWORD_OF_THE_OWNER;
    private static final String WRONG = "not the password of the owner";

    private final TestClock clock = new TestClock(TestRegistration.NOW);

    private final TestRegistration registration = new TestRegistration();

    private final CurrentPassword currentPassword = registration.currentPassword(clock);

    private final AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    @Test
    void thePasswordOfTheAccountFitsAndAnotherOneDoesNot() {
        assertThat(currentPassword.fits(anna, RIGHT)).isTrue();
        assertThat(currentPassword.fits(anna, WRONG)).isFalse();
    }

    @Test
    void aFormWithAWrongCurrentPasswordIsAnsweredAsAFaultOfItsField() {
        assertThat(CurrentPassword.FAULT).isEqualTo(new Violation("currentPassword", "incorrect"));
    }

    @Test
    void afterThreeWrongPasswordsTheNextOneIsToldToWaitEvenWhenItIsRight() {
        currentPassword.fits(anna, WRONG);
        currentPassword.fits(anna, WRONG);
        currentPassword.fits(anna, WRONG);

        assertThatThrownBy(() -> currentPassword.fits(anna, RIGHT))
                .isInstanceOfSatisfying(RefusalException.class, refusal -> {
                    assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS);
                    assertThat(refusal.getRetryAfter()).isEqualTo(Duration.ofSeconds(60));
                });
    }

    @Test
    void duringAPauseThePasswordIsNotCheckedAtAll() {
        currentPassword.fits(anna, WRONG);
        currentPassword.fits(anna, WRONG);
        currentPassword.fits(anna, WRONG);
        registration.encoder.checkedAgainst.clear();

        assertThatThrownBy(() -> currentPassword.fits(anna, RIGHT)).isInstanceOf(RefusalException.class);

        assertThat(registration.encoder.checkedAgainst).isEmpty();
    }

    @Test
    void whenThePauseIsOverTheRightPasswordFits() {
        currentPassword.fits(anna, WRONG);
        currentPassword.fits(anna, WRONG);
        currentPassword.fits(anna, WRONG);
        clock.advance(Duration.ofSeconds(60));

        assertThat(currentPassword.fits(anna, RIGHT)).isTrue();
    }

    @Test
    void theRightPasswordStartsTheCountAnew() {
        currentPassword.fits(anna, WRONG);
        currentPassword.fits(anna, WRONG);

        assertThat(currentPassword.fits(anna, RIGHT)).isTrue();

        assertThat(registration.attempts.rows).isEmpty();
        currentPassword.fits(anna, WRONG);
        currentPassword.fits(anna, WRONG);
        assertThat(currentPassword.fits(anna, RIGHT)).isTrue();
    }

    @Test
    void theWrongPasswordsAreCountedApartFromTheSignIn() {
        currentPassword.fits(anna, WRONG);

        assertThat(registration.attempts.rows)
                .extracting(row -> ReflectionTestUtils.getField(row, "kind"))
                .containsExactly(AttemptKind.PASSWORD_CHECK);
    }

    @Test
    void aPasswordLongerThanAnyAcceptedOneIsCountedAsAWrongOneWithoutTheSlowCheck() {
        String tooLong = "quiet walk ".repeat(11) + "12345678";

        assertThat(currentPassword.fits(anna, tooLong)).isFalse();

        assertThat(registration.encoder.checkedAgainst).isEmpty();
        assertThat(registration.attempts.rows).hasSize(1);
    }

    @Test
    void duringAPauseAPasswordThatIsTooLongIsToldToWaitLikeAnyOther() {
        String tooLong = "quiet walk ".repeat(11) + "12345678";
        currentPassword.fits(anna, tooLong);
        currentPassword.fits(anna, tooLong);
        currentPassword.fits(anna, tooLong);

        assertThatThrownBy(() -> currentPassword.fits(anna, tooLong))
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS));
    }

    @Test
    void theLongestAcceptedPasswordIsCheckedAsAPassword() {
        String longest = "quiet walk ".repeat(11) + "1234567";
        ReflectionTestUtils.setField(anna, "passwordHash", TestRegistration.MarkingEncoder.CURRENT + longest);

        assertThat(currentPassword.fits(anna, longest)).isTrue();
    }
}
