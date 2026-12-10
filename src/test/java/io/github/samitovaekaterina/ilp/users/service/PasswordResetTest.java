package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.users.TestLinks;
import io.github.samitovaekaterina.ilp.users.TestMailTexts;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.TestRegistration.MarkingEncoder;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class PasswordResetTest {

    private static final String EMAIL = "anna@example.com";
    private static final long ID_OF_ENGLISH = 1;
    private static final String NEW_PASSWORD = "a new phrase for the account";
    private static final String OLD_HASH = MarkingEncoder.CURRENT + TestRegistration.PASSWORD_OF_THE_OWNER;
    private static final String LINK_WITHOUT_THE_VALUE = "https://ilp.test/password-reset#";

    private final TestClock clock = new TestClock(TestRegistration.NOW);

    private final TestRegistration registration = new TestRegistration();

    private final PasswordReset reset = registration.passwordReset(clock);

    private AppUser anna;

    @BeforeEach
    void anAccountWithAConfirmedAddressExists() {
        anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        anna.confirmEmail(TestRegistration.NOW);
    }

    @Test
    void theLetterGoesToTheAddressOfTheAccountInTheLanguageOfItsScreenWithALinkToTheFrontEnd() {
        reset.sendLetterTo(EMAIL);

        Mail letter = theOnlyLetter();
        String link = LINK_WITHOUT_THE_VALUE + TestLinks.valueFrom(letter);
        assertThat(letter)
                .isEqualTo(new Mail(
                        EMAIL,
                        TestMailTexts.RUSSIAN_SUBJECT_OF_PASSWORD_RESET,
                        TestMailTexts.russianTextOfPasswordReset(link)));
    }

    @Test
    void anAccountWithTheEnglishScreenGetsTheEnglishLetter() {
        ReflectionTestUtils.setField(anna, "interfaceLanguageId", ID_OF_ENGLISH);

        reset.sendLetterTo(EMAIL);

        Mail letter = theOnlyLetter();
        String link = LINK_WITHOUT_THE_VALUE + TestLinks.valueFrom(letter);
        assertThat(letter)
                .isEqualTo(new Mail(
                        EMAIL,
                        TestMailTexts.ENGLISH_SUBJECT_OF_PASSWORD_RESET,
                        TestMailTexts.englishTextOfPasswordReset(link)));
    }

    @Test
    void theAddressFitsInAnyCaseOfItsLettersAndWithSpacesAround() {
        reset.sendLetterTo("  Anna@Example.COM ");

        assertThat(theOnlyLetter().to()).isEqualTo(EMAIL);
    }

    @Test
    void anAddressWithoutAnAccountGetsNoLetterAndNoRefusal() {
        reset.sendLetterTo("nobody@example.com");

        assertThat(registration.queuedLetters.letters()).isEmpty();
        assertThat(registration.links.rows).isEmpty();
    }

    @Test
    void theSearchForTheAccountAndTheLetterAreLeftForAfterTheAnswerForAnyAddress() {
        registration.preparationsWait = true;

        reset.sendLetterTo(EMAIL);
        reset.sendLetterTo("nobody@example.com");

        // The answer is given at this point: nothing has been looked up or written for either address.
        assertThat(registration.waitingPreparations).hasSize(2);
        assertThat(registration.queuedLetters.letters()).isEmpty();
        assertThat(registration.links.rows).isEmpty();

        registration.waitingPreparations.forEach(Runnable::run);

        assertThat(theOnlyLetter().to()).isEqualTo(EMAIL);
    }

    @Test
    void anAccountWhoseAddressIsNotConfirmedGetsNoLetterAndNoRefusal() {
        ReflectionTestUtils.setField(anna, "emailConfirmedAt", null);

        reset.sendLetterTo(EMAIL);

        assertThat(registration.queuedLetters.letters()).isEmpty();
        assertThat(registration.links.rows).isEmpty();
    }

    @Test
    void theFourthRequestForALetterInARowIsPausedForAMinute() {
        reset.sendLetterTo(EMAIL);
        reset.sendLetterTo(EMAIL);
        reset.sendLetterTo(EMAIL);

        assertPausedForAMinute(() -> reset.sendLetterTo(EMAIL));
        assertThat(registration.queuedLetters.letters()).hasSize(3);
    }

    @Test
    void theRequestsAreCountedForAnAddressWithoutAnAccountToo() {
        reset.sendLetterTo("nobody@example.com");
        reset.sendLetterTo("nobody@example.com");
        reset.sendLetterTo("Nobody@Example.com");

        assertPausedForAMinute(() -> reset.sendLetterTo("nobody@example.com"));
    }

    @Test
    void aLetterAskedForAgainBringsANewLinkAndClosesTheEarlierOne() {
        reset.sendLetterTo(EMAIL);
        reset.sendLetterTo(EMAIL);

        List<Mail> letters = registration.queuedLetters.letters();
        assertThat(letters).hasSize(2);
        assertRefused(
                () -> reset.setNewPassword(TestLinks.valueFrom(letters.get(0)), NEW_PASSWORD), ErrorCode.LINK_USED);
        reset.setNewPassword(TestLinks.valueFrom(letters.get(1)), NEW_PASSWORD);
        assertThat(anna.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + NEW_PASSWORD);
    }

    @Test
    void theValueFromTheLetterSetsTheNewPasswordOnce() {
        String value = valueFromTheLetter();

        reset.setNewPassword(value, NEW_PASSWORD);

        assertThat(anna.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + NEW_PASSWORD);
        assertRefused(() -> reset.setNewPassword(value, "one more phrase for the account"), ErrorCode.LINK_USED);
        assertThat(anna.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + NEW_PASSWORD);
    }

    @Test
    void theLinkWorksForAnHourAndNotLonger() {
        String value = valueFromTheLetter();
        clock.advance(Duration.ofHours(1));

        assertRefused(() -> reset.setNewPassword(value, NEW_PASSWORD), ErrorCode.LINK_EXPIRED);
        assertThat(anna.getPasswordHash()).isEqualTo(OLD_HASH);
    }

    @Test
    void aValueThatStandsInNoLetterIsRefusedBeforeThePasswordIsCheckedOrHashed() {
        valueFromTheLetter();

        // The leaked password would be refused too: the refusal names the value, so the value was looked at first.
        assertFault(
                () -> reset.setNewPassword("not-a-value-from-a-letter", TestRegistration.LEAKED_PASSWORD),
                new Violation("value", "unknown"));
        assertThat(registration.encoder.encoded).isEmpty();
        assertThat(anna.getPasswordHash()).isEqualTo(OLD_HASH);
    }

    @Test
    void theValueOfALetterThatConfirmsTheAddressSetsNoPassword() {
        // A letter to confirm the address is given only while the address is not confirmed.
        ReflectionTestUtils.setField(anna, "emailConfirmedAt", null);
        registration.emailConfirmation(clock).sendLetterTo(anna);
        String valueOfTheOtherLetter = TestLinks.valueFrom(theOnlyLetter());

        assertFault(() -> reset.setNewPassword(valueOfTheOtherLetter, NEW_PASSWORD), new Violation("value", "unknown"));
        assertThat(anna.getPasswordHash()).isEqualTo(OLD_HASH);
    }

    @Test
    void aPasswordThatIsTooShortIsRefusedAndTheLinkStillWorks() {
        String value = valueFromTheLetter();

        assertFault(() -> reset.setNewPassword(value, "too short"), new Violation("password", "size"));
        assertThat(registration.encoder.encoded).isEmpty();
        assertThat(anna.getPasswordHash()).isEqualTo(OLD_HASH);

        reset.setNewPassword(value, NEW_PASSWORD);
        assertThat(anna.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + NEW_PASSWORD);
    }

    @Test
    void aPasswordFromTheListOfLeakedOnesIsRefusedAndTheLinkStillWorks() {
        String value = valueFromTheLetter();

        assertFault(
                () -> reset.setNewPassword(value, TestRegistration.LEAKED_PASSWORD),
                new Violation("password", "compromised"));
        assertThat(anna.getPasswordHash()).isEqualTo(OLD_HASH);

        reset.setNewPassword(value, NEW_PASSWORD);
        assertThat(anna.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + NEW_PASSWORD);
    }

    @Test
    void afterTheChangeEverySessionOfThePersonIsClosedAndTheSessionsOfOthersStay() {
        long someoneElse = 999;
        registration.sessions.sessionOf(TestRegistration.ID_OF_THE_OWNER);
        registration.sessions.sessionOf(TestRegistration.ID_OF_THE_OWNER);
        String ofSomeoneElse = registration.sessions.sessionOf(someoneElse);

        reset.setNewPassword(valueFromTheLetter(), NEW_PASSWORD);

        assertThat(registration.sessions.open()).containsExactly(ofSomeoneElse);
    }

    @Test
    void aRefusedChangeClosesNoSession() {
        String ofAnna = registration.sessions.sessionOf(TestRegistration.ID_OF_THE_OWNER);
        String value = valueFromTheLetter();

        assertFault(() -> reset.setNewPassword(value, "too short"), new Violation("password", "size"));

        assertThat(registration.sessions.open()).containsExactly(ofAnna);
    }

    @Test
    void afterTheChangeTheCountOfWrongPasswordsAtSignInStartsAnew() {
        registration.attempts.counter(clock).tryAttempt(AttemptKind.SIGN_IN, EMAIL);
        registration.attempts.counter(clock).tryAttempt(AttemptKind.SIGN_IN, "boris@example.com");
        assertThat(registration.attempts.rows).hasSize(2);

        reset.setNewPassword(valueFromTheLetter(), NEW_PASSWORD);

        // What stays: the count of the other address and the count of the request for the letter.
        assertThat(registration.attempts.rows)
                .extracting(row -> ReflectionTestUtils.getField(row, "kind"))
                .containsExactly(AttemptKind.SIGN_IN, AttemptKind.LETTER_REQUEST);
    }

    @Test
    void afterTheChangeTheOwnerIsToldAboutItInTheLanguageOfTheScreen() {
        reset.setNewPassword(valueFromTheLetter(), NEW_PASSWORD);

        List<Mail> letters = registration.queuedLetters.letters();
        assertThat(letters).hasSize(2);
        assertThat(letters.get(1))
                .isEqualTo(new Mail(
                        EMAIL,
                        TestMailTexts.RUSSIAN_SUBJECT_OF_PASSWORD_CHANGED,
                        TestMailTexts.RUSSIAN_TEXT_OF_PASSWORD_CHANGED));
    }

    @Test
    void anAccountWithTheEnglishScreenIsToldAboutTheChangeInEnglish() {
        ReflectionTestUtils.setField(anna, "interfaceLanguageId", ID_OF_ENGLISH);

        reset.setNewPassword(valueFromTheLetter(), NEW_PASSWORD);

        assertThat(registration.queuedLetters.letters().get(1))
                .isEqualTo(new Mail(
                        EMAIL,
                        TestMailTexts.ENGLISH_SUBJECT_OF_PASSWORD_CHANGED,
                        TestMailTexts.ENGLISH_TEXT_OF_PASSWORD_CHANGED));
    }

    @Test
    void aRefusedChangeTellsTheOwnerNothing() {
        String value = valueFromTheLetter();

        assertFault(() -> reset.setNewPassword(value, "too short"), new Violation("password", "size"));

        assertThat(registration.queuedLetters.letters()).hasSize(1);
    }

    @Test
    void aLetterAboutTheChangeThatCouldNotBeSentDoesNotUndoTheChange() {
        String value = valueFromTheLetter();
        registration.sessions.sessionOf(TestRegistration.ID_OF_THE_OWNER);
        registration.queuedLetters.failFromNowOn();

        reset.setNewPassword(value, NEW_PASSWORD);

        assertThat(anna.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + NEW_PASSWORD);
        assertThat(registration.sessions.open()).isEmpty();
        // Only the letter with the link, sent before the failure.
        assertThat(registration.queuedLetters.letters()).hasSize(1);
    }

    @Test
    void theLettersAreHandedOverToBeSentLaterAndNotSentAtOnce() {
        reset.setNewPassword(valueFromTheLetter(), NEW_PASSWORD);

        assertThat(registration.queuedLetters.letters()).hasSize(2);
        assertThat(registration.letters.letters()).isEmpty();
    }

    private String valueFromTheLetter() {
        reset.sendLetterTo(EMAIL);
        return TestLinks.valueFrom(theOnlyLetter());
    }

    private Mail theOnlyLetter() {
        List<Mail> letters = registration.queuedLetters.letters();
        assertThat(letters).hasSize(1);
        return letters.get(0);
    }

    private static void assertRefused(Runnable action, ErrorCode reason) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(reason));
    }

    private static void assertPausedForAMinute(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(RefusalException.class, refusal -> {
            assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS);
            assertThat(refusal.getRetryAfter()).isEqualTo(Duration.ofSeconds(60));
        });
    }

    private static void assertFault(Runnable action, Violation fault) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal -> assertThat(refusal.getViolations()).containsExactly(fault));
    }
}
