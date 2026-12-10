package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.users.TestMailTexts;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.TestRegistration.MarkingEncoder;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.List;
import org.junit.jupiter.api.Test;

class PasswordChangeTest {

    private static final String EMAIL = "anna@example.com";
    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;
    private static final String CURRENT = TestRegistration.PASSWORD_OF_THE_OWNER;
    private static final String WRONG = "not the password of the owner";
    private static final String NEW_PASSWORD = "a new phrase for the account";
    private static final String OLD_HASH = MarkingEncoder.CURRENT + CURRENT;
    private static final Violation WRONG_CURRENT_PASSWORD = new Violation("currentPassword", "incorrect");

    // What the check of a form without faults hands over.
    private static final List<Violation> NO_FAULTS = List.of();

    private final TestClock clock = new TestClock(TestRegistration.NOW);

    private final TestRegistration registration = new TestRegistration();

    private final PasswordChange passwordChange = registration.passwordChange(clock);

    private final AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    private final RequestSession sessionOfTheRequest = registration.signedIn(ANNA);

    @Test
    void withTheCurrentPasswordTheNewOneIsSaved() {
        passwordChange.change(ANNA, CURRENT, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS);

        assertThat(anna.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + NEW_PASSWORD);
    }

    @Test
    void theChangeReturnsTheMarkOfTheNewPasswordForTheSessionThatGoesOn() {
        String mark = passwordChange
                .change(ANNA, CURRENT, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS)
                .signInMark();

        assertThat(mark)
                .isEqualTo(SignInMark.of(MarkingEncoder.CURRENT + NEW_PASSWORD, EMAIL))
                .isEqualTo(SignInMark.of(anna));
    }

    @Test
    void aPasswordReplacedDuringTheCheckOfTheCurrentOneIsNotWrittenOverAndTheSessionIsOver() {
        String setByALetter = MarkingEncoder.CURRENT + "a password set by a letter";
        String onAnotherDevice = registration.sessions.sessionOf(ANNA);
        registration.encoder.duringTheCheck = () -> anna.changePasswordHash(setByALetter);

        assertRefused(
                () -> passwordChange.change(ANNA, CURRENT, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS),
                ErrorCode.UNAUTHENTICATED);

        assertThat(anna.getPasswordHash()).isEqualTo(setByALetter);
        // Nothing of a change has happened: no session is closed by this request and no letter is written.
        assertThat(registration.sessions.open()).containsExactly(sessionOfTheRequest.id(), onAnotherDevice);
        assertThat(registration.queuedLetters.letters()).isEmpty();
    }

    @Test
    void aSessionLetInByTheAddressBeforeItWasCorrectedOnAnotherDeviceChangesNoPassword() {
        String onAnotherDevice = registration.sessions.sessionOf(ANNA);
        // The correction has closed this session, and the request had passed the check of sessions before that.
        anna.correctEmail("anna.right@example.com");

        assertRefused(
                () -> passwordChange.change(ANNA, CURRENT, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS),
                ErrorCode.UNAUTHENTICATED);

        assertThat(anna.getPasswordHash()).isEqualTo(OLD_HASH);
        assertThat(registration.sessions.open()).containsExactly(sessionOfTheRequest.id(), onAnotherDevice);
        assertThat(registration.queuedLetters.letters()).isEmpty();
    }

    @Test
    void afterTheChangeTheOtherSessionsOfThePersonAreClosedAndTheOneOfTheRequestGoesOn() {
        registration.sessions.sessionOf(ANNA);
        String ofSomeoneElse = registration.sessions.sessionOf(TestRegistration.ID_OF_ANOTHER_ACCOUNT);

        passwordChange.change(ANNA, CURRENT, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS);

        assertThat(registration.sessions.open()).containsExactly(sessionOfTheRequest.id(), ofSomeoneElse);
    }

    @Test
    void afterTheChangeTheOwnerIsToldAboutItInTheLanguageOfTheScreen() {
        passwordChange.change(ANNA, CURRENT, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS);

        assertThat(registration.queuedLetters.letters())
                .containsExactly(new Mail(
                        EMAIL,
                        TestMailTexts.RUSSIAN_SUBJECT_OF_PASSWORD_CHANGED,
                        TestMailTexts.RUSSIAN_TEXT_OF_PASSWORD_CHANGED));
    }

    @Test
    void withoutTheCurrentPasswordNothingChanges() {
        registration.sessions.sessionOf(ANNA);

        assertFaults(
                () -> passwordChange.change(ANNA, WRONG, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS),
                WRONG_CURRENT_PASSWORD);

        assertThat(anna.getPasswordHash()).isEqualTo(OLD_HASH);
        assertThat(registration.encoder.encoded).isEmpty();
        assertThat(registration.sessions.open()).hasSize(2);
        assertThat(registration.queuedLetters.letters()).isEmpty();
    }

    @Test
    void aNewPasswordThatBreaksTheRuleIsRefusedAndNothingChanges() {
        assertFaults(
                () -> passwordChange.change(ANNA, CURRENT, "too short", sessionOfTheRequest, NO_FAULTS),
                new Violation("password", "size"));
        assertFaults(
                () -> passwordChange.change(
                        ANNA, CURRENT, TestRegistration.LEAKED_PASSWORD, sessionOfTheRequest, NO_FAULTS),
                new Violation("password", "compromised"));

        assertThat(anna.getPasswordHash()).isEqualTo(OLD_HASH);
        assertThat(registration.queuedLetters.letters()).isEmpty();
    }

    @Test
    void oneAnswerNamesBothTheWrongCurrentPasswordAndTheFaultOfTheNewOne() {
        assertFaults(
                () -> passwordChange.change(ANNA, WRONG, "too short", sessionOfTheRequest, NO_FAULTS),
                WRONG_CURRENT_PASSWORD,
                new Violation("password", "size"));

        assertThat(anna.getPasswordHash()).isEqualTo(OLD_HASH);
    }

    @Test
    void theFourthWrongCurrentPasswordInARowIsPaused() {
        for (int attempt = 1; attempt <= 3; attempt++) {
            assertFaults(
                    () -> passwordChange.change(ANNA, WRONG, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS),
                    WRONG_CURRENT_PASSWORD);
        }

        assertRefused(
                () -> passwordChange.change(ANNA, CURRENT, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS),
                ErrorCode.TOO_MANY_ATTEMPTS);
        assertThat(anna.getPasswordHash()).isEqualTo(OLD_HASH);
    }

    @Test
    void aFaultTheCheckOfTheFormHasFoundAndABrokenRuleComeInOneAnswer() {
        Violation emptyCurrentPassword = new Violation("currentPassword", "not-blank");

        assertFaults(
                () -> passwordChange.change(
                        ANNA, null, "too short", sessionOfTheRequest, List.of(emptyCurrentPassword)),
                emptyCurrentPassword,
                new Violation("password", "size"));

        assertThat(anna.getPasswordHash()).isEqualTo(OLD_HASH);
    }

    @Test
    void aFieldTheCheckOfTheFormHasNamedIsNotCheckedAgainAndNotCountedAsAWrongPassword() {
        Violation emptyCurrentPassword = new Violation("currentPassword", "not-blank");
        Violation emptyPassword = new Violation("password", "not-blank");

        assertFaults(
                () -> passwordChange.change(
                        ANNA, null, NEW_PASSWORD, sessionOfTheRequest, List.of(emptyCurrentPassword)),
                emptyCurrentPassword);
        assertFaults(
                () -> passwordChange.change(ANNA, WRONG, null, sessionOfTheRequest, List.of(emptyPassword)),
                emptyPassword,
                WRONG_CURRENT_PASSWORD);

        // Only the second form named a current password, so only that one was checked and counted.
        assertThat(registration.encoder.checkedAgainst).hasSize(1);
        assertThat(registration.attempts.rows).hasSize(1);
        assertThat(anna.getPasswordHash()).isEqualTo(OLD_HASH);
    }

    @Test
    void aLetterAboutTheChangeThatCouldNotBeSentDoesNotUndoTheChange() {
        registration.sessions.sessionOf(ANNA);
        registration.queuedLetters.failFromNowOn();

        passwordChange.change(ANNA, CURRENT, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS);

        assertThat(anna.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + NEW_PASSWORD);
        assertThat(registration.sessions.open()).containsExactly(sessionOfTheRequest.id());
        assertThat(registration.queuedLetters.letters()).isEmpty();
    }

    @Test
    void aSessionWhoseAccountIsGoneIsNotSignedInAnyMore() {
        long noSuchUser = 999;

        assertRefused(
                () -> passwordChange.change(noSuchUser, CURRENT, NEW_PASSWORD, sessionOfTheRequest, NO_FAULTS),
                ErrorCode.UNAUTHENTICATED);
    }

    private static void assertRefused(Runnable action, ErrorCode reason) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(reason));
    }

    private static void assertFaults(Runnable action, Violation... faults) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal -> assertThat(refusal.getViolations()).containsExactly(faults));
    }
}
