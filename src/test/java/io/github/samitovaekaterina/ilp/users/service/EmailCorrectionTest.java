package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.users.TestLinks;
import io.github.samitovaekaterina.ilp.users.TestMailTexts;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.RegistrationRole;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

class EmailCorrectionTest {

    private static final String MISTYPED = "anna@exampel.com";
    private static final String RIGHT = "anna@example.com";
    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;
    private static final String CURRENT = TestRegistration.PASSWORD_OF_THE_OWNER;
    private static final String WRONG = "not the password of the owner";

    // What the check of a form without faults hands over.
    private static final List<Violation> NO_FAULTS = List.of();

    private final TestClock clock = new TestClock(TestRegistration.NOW);

    private final TestRegistration registration = new TestRegistration();

    private final EmailCorrection correction = registration.emailCorrection(clock);

    private final EmailConfirmation confirmation = registration.emailConfirmation(clock);

    private final AppUser anna = registration.alreadyRegistered(MISTYPED, TestRegistration.ID_OF_RUSSIAN);

    private final RequestSession sessionOfTheRequest = registration.signedIn(ANNA);

    @Test
    void theNewAddressIsSavedInTheFormAnAddressIsStoredInAndTheSessionIsToldAboutIt() {
        SessionStart corrected =
                correction.correct(ANNA, CURRENT, "  Anna@Example.COM ", sessionOfTheRequest, NO_FAULTS);

        assertThat(anna.getEmail()).isEqualTo(RIGHT);
        assertThat(anna.isEmailConfirmed()).isFalse();
        assertThat(corrected.user()).isEqualTo(new SignedInUser(ANNA, RIGHT, Set.of(Role.LEARNER)));
        // The session of the request goes on with the new address; one let in by the earlier address does not.
        assertThat(corrected.signInMark())
                .isEqualTo(SignInMark.of(anna))
                .isNotEqualTo(SignInMark.of(anna.getPasswordHash(), MISTYPED));
    }

    @Test
    void aConfirmationLetterGoesToTheNewAddressAndItsLinkConfirmsIt() {
        correction.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS);

        List<Mail> letters = registration.queuedLetters.letters();
        assertThat(letters).hasSize(1);
        assertThat(letters.get(0).to()).isEqualTo(RIGHT);
        assertThat(letters.get(0).subject()).isEqualTo(TestMailTexts.RUSSIAN_SUBJECT_OF_EMAIL_CONFIRMATION);
        confirmation.confirm(TestLinks.valueFrom(letters.get(0)));
        assertThat(anna.isEmailConfirmed()).isTrue();
    }

    @Test
    void theLinkSentToTheEarlierAddressStopsWorking() {
        confirmation.sendLetterTo(anna);
        String sentToTheMistypedAddress =
                TestLinks.valueFrom(registration.queuedLetters.letters().get(0));

        correction.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS);

        assertRefused(() -> confirmation.confirm(sentToTheMistypedAddress), ErrorCode.LINK_USED);
        assertThat(anna.isEmailConfirmed()).isFalse();
    }

    @Test
    void theLinkSentToTheEarlierAddressStopsWorkingAlsoWhenNoNewLetterCanBeWritten() {
        confirmation.sendLetterTo(anna);
        String sentToTheMistypedAddress =
                TestLinks.valueFrom(registration.queuedLetters.letters().get(0));
        // Without the address of the front end no letter is written, so no new link closes the earlier one.
        EmailCorrection withoutLetters = registration.emailCorrection(
                clock, new LinkSettings("", TestLinks.EMAIL_CONFIRMATION_LIFETIME, TestLinks.PASSWORD_RESET_LIFETIME));

        withoutLetters.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS);

        assertRefused(() -> confirmation.confirm(sentToTheMistypedAddress), ErrorCode.LINK_USED);
        assertThat(anna.isEmailConfirmed()).isFalse();
        assertThat(registration.queuedLetters.letters()).hasSize(1);
    }

    @Test
    void anAddressConfirmedBetweenTheSavingAndItsLetterEndsTheCorrectionAsASuccessWithoutTheLetter() {
        registration.sessions.sessionOf(ANNA);
        // A letter asked for on another device is confirmed while this correction is being saved.
        registration.links.accountsById = id -> {
            anna.confirmEmail(TestRegistration.NOW);
            return Optional.of(anna);
        };

        SessionStart corrected = correction.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS);

        assertThat(anna.getEmail()).isEqualTo(RIGHT);
        assertThat(anna.isEmailConfirmed()).isTrue();
        assertThat(registration.queuedLetters.letters()).isEmpty();
        // The session of the request goes on with the mark of the new address, the other one is closed.
        assertThat(corrected.signInMark()).isEqualTo(SignInMark.of(anna));
        assertThat(registration.sessions.open()).containsExactly(sessionOfTheRequest.id());
    }

    @Test
    void theOtherSessionsOfThePersonAreClosedAndTheOneOfTheRequestGoesOn() {
        registration.sessions.sessionOf(ANNA);
        String ofSomeoneElse = registration.sessions.sessionOf(TestRegistration.ID_OF_ANOTHER_ACCOUNT);

        correction.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS);

        assertThat(registration.sessions.open()).containsExactly(sessionOfTheRequest.id(), ofSomeoneElse);
    }

    @Test
    void aLetterAskedForBeforeTheCorrectionGoesToTheCorrectedAddressAndItsLinkConfirmsThatAddress() {
        AppUser readBeforeTheCorrection = new AppUser(
                MISTYPED,
                anna.getPasswordHash(),
                TestRegistration.ID_OF_LITHUANIA,
                AgeGroup.ADULT,
                RegistrationRole.LEARNER,
                TestRegistration.ID_OF_RUSSIAN,
                TestRegistration.NOW,
                "Europe/Vilnius",
                null);
        ReflectionTestUtils.setField(readBeforeTheCorrection, "id", ANNA);
        correction.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS);

        confirmation.sendLetterTo(readBeforeTheCorrection);

        List<Mail> letters = registration.queuedLetters.letters();
        assertThat(letters).hasSize(2);
        assertThat(letters.get(1).to()).isEqualTo(RIGHT);
        confirmation.confirm(TestLinks.valueFrom(letters.get(1)));
        assertThat(anna.isEmailConfirmed()).isTrue();
    }

    @Test
    void aPasswordReplacedDuringTheCheckCorrectsNoAddressClosesNoSessionAndWritesNoLetter() {
        String onAnotherDevice = registration.sessions.sessionOf(ANNA);
        registration.encoder.duringTheCheck = () -> anna.changePasswordHash("hashed:a password set by a letter");

        assertRefused(
                () -> correction.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS),
                ErrorCode.UNAUTHENTICATED);

        assertNothingHasChanged();
        assertThat(registration.sessions.open()).containsExactly(sessionOfTheRequest.id(), onAnotherDevice);
    }

    @Test
    void aSessionLetInByThePasswordBeforeItWasChangedOnAnotherDeviceCorrectsNoAddress() {
        String onAnotherDevice = registration.sessions.sessionOf(ANNA);
        // The new password is known to the person: the form is right, the session is the one that is behind.
        anna.changePasswordHash("hashed:the password set on another device");

        assertRefused(
                () -> correction.correct(
                        ANNA, "the password set on another device", RIGHT, sessionOfTheRequest, NO_FAULTS),
                ErrorCode.UNAUTHENTICATED);

        assertNothingHasChanged();
        assertThat(registration.sessions.open()).containsExactly(sessionOfTheRequest.id(), onAnotherDevice);
    }

    @Test
    void withoutTheCurrentPasswordNothingChanges() {
        registration.sessions.sessionOf(ANNA);

        assertThatThrownBy(() -> correction.correct(ANNA, WRONG, RIGHT, sessionOfTheRequest, NO_FAULTS))
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal -> assertThat(refusal.getViolations())
                                .containsExactly(new Violation("currentPassword", "incorrect")));

        assertNothingHasChanged();
        assertThat(registration.sessions.open()).hasSize(2);
    }

    @Test
    void aConfirmedAddressIsNotCorrectedWhateverThePassword() {
        anna.confirmEmail(TestRegistration.NOW);

        assertRefused(
                () -> correction.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS),
                ErrorCode.EMAIL_ALREADY_CONFIRMED);
        assertRefused(
                () -> correction.correct(ANNA, WRONG, RIGHT, sessionOfTheRequest, NO_FAULTS),
                ErrorCode.EMAIL_ALREADY_CONFIRMED);

        assertNothingHasChanged();
        // The password was not asked about, so nothing was counted either.
        assertThat(registration.attempts.rows).isEmpty();
    }

    @Test
    void theAddressOfAnotherAccountIsRefusedAndNothingChanges() {
        registration.anotherAccount("boris@example.com");
        registration.sessions.sessionOf(ANNA);

        assertRefused(
                () -> correction.correct(ANNA, CURRENT, "Boris@Example.com", sessionOfTheRequest, NO_FAULTS),
                ErrorCode.EMAIL_TAKEN);

        assertNothingHasChanged();
        assertThat(registration.sessions.open()).hasSize(2);
    }

    @Test
    void anAddressTakenByAnotherAccountAtTheSameMomentIsRefusedAsTaken() {
        registration.anotherAccountTakesTheAddressFirst = true;

        assertRefused(
                () -> correction.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS), ErrorCode.EMAIL_TAKEN);

        assertNothingHasChanged();
    }

    @Test
    void anotherRefusalOfTheDatabaseIsNotNamedATakenAddress() {
        registration.theDatabaseRefusesTheCorrection = true;

        assertThatThrownBy(() -> correction.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertNothingHasChanged();
    }

    @Test
    void theFourthCorrectionToOneAddressInARowIsPausedAsARequestForALetter() {
        // The session goes on with what each correction returns, as the controller keeps it.
        RequestSession session = sessionOfTheRequest;
        for (int request = 1; request <= 3; request++) {
            SessionStart goesOn = correction.correct(ANNA, CURRENT, RIGHT, session, NO_FAULTS);
            session = new RequestSession(session.id(), goesOn.signInMark());
        }
        RequestSession ofTheFourthRequest = session;

        assertThatThrownBy(() -> correction.correct(ANNA, CURRENT, RIGHT, ofTheFourthRequest, NO_FAULTS))
                .isInstanceOfSatisfying(RefusalException.class, refusal -> {
                    assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS);
                    assertThat(refusal.getRetryAfter()).isEqualTo(Duration.ofSeconds(60));
                });
        assertThat(registration.queuedLetters.letters()).hasSize(3);
    }

    @Test
    void theFourthWrongCurrentPasswordInARowIsPaused() {
        for (int attempt = 1; attempt <= 3; attempt++) {
            assertThatThrownBy(() -> correction.correct(ANNA, WRONG, RIGHT, sessionOfTheRequest, NO_FAULTS))
                    .isInstanceOf(InvalidInputException.class);
        }

        assertRefused(
                () -> correction.correct(ANNA, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS),
                ErrorCode.TOO_MANY_ATTEMPTS);
        assertNothingHasChanged();
    }

    @Test
    void aFaultTheCheckOfTheFormHasFoundAndAWrongCurrentPasswordComeInOneAnswer() {
        Violation notAnAddress = new Violation("email", "email");

        assertFaults(
                () -> correction.correct(ANNA, WRONG, "not an address", sessionOfTheRequest, List.of(notAnAddress)),
                notAnAddress,
                new Violation("currentPassword", "incorrect"));

        assertNothingHasChanged();
    }

    @Test
    void aFormWithAFaultCorrectsNothingEvenWithTheRightCurrentPassword() {
        Violation emptyAddress = new Violation("email", "not-blank");

        assertFaults(
                () -> correction.correct(ANNA, CURRENT, null, sessionOfTheRequest, List.of(emptyAddress)),
                emptyAddress);

        assertNothingHasChanged();
    }

    @Test
    void aCurrentPasswordTheCheckOfTheFormHasNamedIsNotCheckedAndNotCountedAsWrong() {
        Violation emptyCurrentPassword = new Violation("currentPassword", "not-blank");

        assertFaults(
                () -> correction.correct(ANNA, null, RIGHT, sessionOfTheRequest, List.of(emptyCurrentPassword)),
                emptyCurrentPassword);

        assertThat(registration.encoder.checkedAgainst).isEmpty();
        assertThat(registration.attempts.rows).isEmpty();
        assertNothingHasChanged();
    }

    @Test
    void aSessionWhoseAccountIsGoneIsNotSignedInAnyMore() {
        long noSuchUser = 999;

        assertRefused(
                () -> correction.correct(noSuchUser, CURRENT, RIGHT, sessionOfTheRequest, NO_FAULTS),
                ErrorCode.UNAUTHENTICATED);
    }

    private void assertNothingHasChanged() {
        assertThat(anna.getEmail()).isEqualTo(MISTYPED);
        assertThat(registration.queuedLetters.letters()).isEmpty();
    }

    private static void assertFaults(Runnable action, Violation... faults) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal -> assertThat(refusal.getViolations()).containsExactly(faults));
    }

    private static void assertRefused(Runnable action, ErrorCode reason) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(reason));
    }
}
