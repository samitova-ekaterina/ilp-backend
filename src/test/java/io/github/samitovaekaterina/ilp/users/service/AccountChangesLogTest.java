package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.users.TestLinks;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

// The owner of the account has the number 7 here.
class AccountChangesLogTest {

    private static final String MISTYPED = "anna@exampel.com";

    private static final String RIGHT = "anna@example.com";

    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;

    private static final String CURRENT = TestRegistration.PASSWORD_OF_THE_OWNER;

    private static final String WRONG = "not what the owner has chosen";

    private static final String NEW_PASSWORD = "a new phrase for the account";

    private static final String ONE_MORE_PASSWORD = "one more phrase after the letter";

    // What the check of a form without faults hands over.
    private static final List<Violation> NO_FAULTS = List.of();

    private final TestClock clock = new TestClock(TestRegistration.NOW);

    private final TestRegistration registration = new TestRegistration();

    private final EmailConfirmation confirmation = registration.emailConfirmation(clock);

    private final PasswordReset reset = registration.passwordReset(clock);

    private final PasswordChange passwordChange = registration.passwordChange(clock);

    private final EmailCorrection correction = registration.emailCorrection(clock);

    private final Teaching teaching = registration.teaching();

    private final CurrentPassword currentPassword = registration.currentPassword(clock);

    private final AppUser anna = registration.alreadyRegistered(MISTYPED, TestRegistration.ID_OF_RUSSIAN);

    private final RequestSession sessionOfTheRequest = registration.signedIn(ANNA);

    // Of the whole package: a line of any class that takes part in a change is caught, not only of the expected one.
    private final CapturedLog log = CapturedLog.ofThePackageOf(Accounts.class);

    @AfterEach
    void stopCapturing() {
        log.close();
    }

    @Test
    void aConfirmedAddressIsWrittenAsAnEventWithTheNumberOfTheUser() {
        confirmation.sendLetterTo(anna);

        confirmation.confirm(valueFromTheLastLetter());

        assertThat(log.lines()).containsExactly("INFO email-confirmation: user 7");
    }

    @Test
    void aPasswordSetByTheLinkFromALetterIsWrittenAsAnEventWithTheNumberOfTheUser() {
        anna.confirmEmail(TestRegistration.NOW);
        reset.sendLetterTo(MISTYPED);

        reset.setNewPassword(valueFromTheLastLetter(), NEW_PASSWORD);

        assertThat(log.lines()).containsExactly("INFO password-reset: user 7");
    }

    @Test
    void aPasswordChangedInTheSettingsIsWrittenAsAnEventWithTheNumberOfTheUser() {
        passwordChange.change(ANNA, CURRENT, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS);

        assertThat(log.lines()).containsExactly("INFO password-change: user 7");
    }

    @Test
    void aCorrectedAddressIsWrittenAsAnEventWithTheNumberOfTheUser() {
        correction.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS);

        assertThat(log.lines()).containsExactly("INFO email-correction: user 7");
    }

    @Test
    void theSwitchITeachIsWrittenAsAnEventWithTheNumberOfTheUser() {
        teaching.start(ANNA, sessionOfTheRequest);

        assertThat(log.lines()).containsExactly("INFO teaching-start: user 7");
    }

    @Test
    void aChangeOfAPasswordReplacedDuringTheCheckIsWrittenAsARefusalOfTheSessionAndNotAsAChange() {
        registration.encoder.duringTheCheck = () -> anna.changePasswordHash("hashed:a password set by a letter");

        assertThatThrownBy(() -> passwordChange.change(ANNA, CURRENT, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS))
                .isInstanceOf(RefusalException.class);

        assertThat(log.lines()).containsExactly("WARN session-check refused: auth.unauthenticated, user 7");
    }

    @Test
    void aCorrectionAfterThePasswordWasReplacedDuringTheCheckIsWrittenAsARefusalOfTheSessionAndNotAsAChange() {
        registration.encoder.duringTheCheck = () -> anna.changePasswordHash("hashed:a password set by a letter");

        assertThatThrownBy(() -> correction.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS))
                .isInstanceOf(RefusalException.class);

        assertThat(log.lines()).containsExactly("WARN session-check refused: auth.unauthenticated, user 7");
    }

    @Test
    void theOtherChangesFromASessionLeftBehindByANewPasswordAreWrittenAsRefusalsOfTheSession() {
        ProfileService profiles = registration.profiles();
        StatisticsConsent statistics = registration.statisticsConsent(clock);
        anna.changePasswordHash("hashed:the password set on another device");

        assertThatThrownBy(() -> profiles.change(ANNA, sessionOfTheRequest, "Anna", null, null))
                .isInstanceOf(RefusalException.class);
        assertThatThrownBy(() -> teaching.start(ANNA, sessionOfTheRequest)).isInstanceOf(RefusalException.class);
        assertThatThrownBy(() -> statistics.answer(ANNA, sessionOfTheRequest, true))
                .isInstanceOf(RefusalException.class);

        assertThat(log.lines())
                .containsExactly(
                        "WARN session-check refused: auth.unauthenticated, user 7",
                        "WARN session-check refused: auth.unauthenticated, user 7",
                        "WARN session-check refused: auth.unauthenticated, user 7");
    }

    @Test
    void aTakenAddressIsNotWrittenAsARefusalOfTheSession() {
        registration.anotherAccount("boris@example.com");

        assertThatThrownBy(() -> correction.correct(ANNA, CURRENT, "boris@example.com", sessionOfTheRequest, NO_FAULTS))
                .isInstanceOf(RefusalException.class);

        assertThat(log.lines()).isEmpty();
    }

    @Test
    void aWrongCurrentPasswordIsWrittenAsARefusalWithTheNumberOfTheUserAndNoChangeIsWritten() {
        assertThatThrownBy(() -> passwordChange.change(ANNA, WRONG, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS))
                .isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> correction.correct(ANNA, WRONG, RIGHT, sessionOfTheRequest, NO_FAULTS))
                .isInstanceOf(InvalidInputException.class);

        assertThat(log.lines())
                .containsExactly(
                        "WARN password-check refused: auth.invalid-credentials, user 7",
                        "WARN password-check refused: auth.invalid-credentials, user 7");
    }

    @Test
    void aCurrentPasswordNamedDuringAPauseIsWrittenAsARefusalOfItsOwnKind() {
        currentPassword.fits(anna, WRONG);
        currentPassword.fits(anna, WRONG);
        currentPassword.fits(anna, WRONG);

        assertThatThrownBy(() -> currentPassword.fits(anna, CURRENT)).isInstanceOf(RefusalException.class);

        assertThat(log.lines()).hasSize(4);
        assertThat(log.lines().get(3)).isEqualTo("WARN password-check refused: auth.too-many-attempts, user 7");
    }

    @Test
    void aRightCurrentPasswordLeavesNoLineAndOneTooLongToBeCheckedIsWrittenAsAWrongOne() {
        currentPassword.fits(anna, CURRENT);
        assertThat(log.lines()).isEmpty();

        currentPassword.fits(anna, "a".repeat(PasswordRules.MAX_LENGTH + 1));

        assertThat(log.lines()).containsExactly("WARN password-check refused: auth.invalid-credentials, user 7");
    }

    @Test
    void neitherAnAddressNorAPasswordNorAValueFromALetterGetsIntoTheLog() {
        SessionStart corrected = correction.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS);
        String valueOfTheConfirmation = valueFromTheLastLetter();
        confirmation.confirm(valueOfTheConfirmation);
        currentPassword.fits(anna, WRONG);
        // The session goes on with the mark the correction returned, as the controller keeps it.
        RequestSession goesOn = new RequestSession(sessionOfTheRequest.id(), corrected.signInMark());
        passwordChange.change(ANNA, CURRENT, NEW_PASSWORD, goesOn, NO_FAULTS);
        reset.sendLetterTo(RIGHT);
        String valueOfTheReset = valueFromTheLastLetter();
        reset.setNewPassword(valueOfTheReset, ONE_MORE_PASSWORD);
        // The new password has closed every session: the switch comes from a session of a new sign-in.
        teaching.start(ANNA, registration.signedIn(ANNA));

        assertThat(log.lines()).hasSize(6);
        assertThat(log.everything())
                .doesNotContain("anna")
                .doesNotContain("example.com")
                .doesNotContain("exampel.com")
                .doesNotContain(CURRENT)
                .doesNotContain(WRONG)
                .doesNotContain(NEW_PASSWORD)
                .doesNotContain(ONE_MORE_PASSWORD)
                .doesNotContain(valueOfTheConfirmation)
                .doesNotContain(valueOfTheReset);
    }

    private String valueFromTheLastLetter() {
        List<Mail> letters = registration.queuedLetters.letters();
        return TestLinks.valueFrom(letters.get(letters.size() - 1));
    }
}
