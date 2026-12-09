package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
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
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class EmailConfirmationTest {

    private static final String EMAIL = "anna@example.com";
    private static final long ID_OF_ENGLISH = 1;
    private static final String LINK_WITHOUT_THE_VALUE = "https://ilp.test/email-confirmation#";

    private final TestClock clock = new TestClock(TestRegistration.NOW);
    private final TestRegistration registration = new TestRegistration();
    private final EmailConfirmation confirmation = registration.emailConfirmation(clock);

    @Test
    void theLetterGoesToTheAddressOfTheAccountInTheLanguageOfItsScreenWithALinkToTheFrontEnd() {
        AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

        confirmation.sendLetterTo(anna);

        Mail letter = theOnlyLetter();
        String link = LINK_WITHOUT_THE_VALUE + TestLinks.valueFrom(letter);
        assertThat(letter)
                .isEqualTo(new Mail(
                        EMAIL,
                        TestMailTexts.RUSSIAN_SUBJECT_OF_EMAIL_CONFIRMATION,
                        TestMailTexts.russianTextOfEmailConfirmation(link)));
    }

    @Test
    void anAccountWithTheEnglishScreenGetsTheEnglishLetter() {
        AppUser anna = registration.alreadyRegistered(EMAIL, ID_OF_ENGLISH);

        confirmation.sendLetterTo(anna);

        Mail letter = theOnlyLetter();
        String link = LINK_WITHOUT_THE_VALUE + TestLinks.valueFrom(letter);
        assertThat(letter)
                .isEqualTo(new Mail(
                        EMAIL,
                        TestMailTexts.ENGLISH_SUBJECT_OF_EMAIL_CONFIRMATION,
                        TestMailTexts.englishTextOfEmailConfirmation(link)));
    }

    @Test
    void theLetterIsHandedOverToBeSentLaterAndNotSentAtOnce() {
        AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

        confirmation.sendLetterTo(anna);

        assertThat(registration.queuedLetters.letters()).hasSize(1);
        assertThat(registration.letters.letters()).isEmpty();
    }

    @Test
    void theValueFromTheLetterConfirmsTheAddress() {
        AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        confirmation.sendLetterTo(anna);
        assertThat(anna.isEmailConfirmed()).isFalse();

        confirmation.confirm(TestLinks.valueFrom(theOnlyLetter()));

        assertThat(anna.isEmailConfirmed()).isTrue();
    }

    @Test
    void theAddressIsConfirmedAtTheMomentTheLinkIsUsed() {
        AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        confirmation.sendLetterTo(anna);
        clock.advance(Duration.ofMinutes(10));

        confirmation.confirm(TestLinks.valueFrom(theOnlyLetter()));

        assertThat(ReflectionTestUtils.getField(anna, "emailConfirmedAt"))
                .isEqualTo(TestRegistration.NOW.plus(Duration.ofMinutes(10)));
    }

    @Test
    void aLinkUsedAfterTheAddressWasConfirmedKeepsTheMomentOfTheFirstConfirmation() {
        AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        confirmation.sendLetterTo(anna);
        String value = TestLinks.valueFrom(theOnlyLetter());
        // Confirmed before this link is used: a link given before the check under the lock may still be open.
        anna.confirmEmail(TestRegistration.NOW);
        clock.advance(Duration.ofHours(1));

        confirmation.confirm(value);

        assertThat(ReflectionTestUtils.getField(anna, "emailConfirmedAt")).isEqualTo(TestRegistration.NOW);
    }

    @Test
    void theLetterAfterAChangeIsNotWrittenForAnAccountWhoseAddressWasConfirmedSinceItWasRead() {
        AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        AppUser readBeforeTheConfirmation = copyOf(anna);
        anna.confirmEmail(TestRegistration.NOW);

        // Not an error: the change that came before the letter is saved, and the aim of the letter is reached.
        confirmation.sendLetterTo(readBeforeTheConfirmation);

        assertThat(registration.queuedLetters.letters()).isEmpty();
        assertThat(registration.links.rows).isEmpty();
    }

    @Test
    void theLetterAfterAChangeForAnAccountRemovedMeanwhileIsRefusedAsNotSignedIn() {
        AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        registration.links.accountsById = id -> Optional.empty();

        assertRefused(() -> confirmation.sendLetterTo(anna), ErrorCode.UNAUTHENTICATED);
        assertThat(registration.queuedLetters.letters()).isEmpty();
    }

    @Test
    void aRequestForOneMoreLetterThatMeetsAConfirmationFinishedMeanwhileIsAnsweredAsConfirmed() {
        AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        // Confirmed after the request has read the account and before its link is given.
        registration.links.accountsById = id -> {
            anna.confirmEmail(TestRegistration.NOW);
            return Optional.of(anna);
        };

        assertRefused(
                () -> confirmation.sendAgain(TestRegistration.ID_OF_THE_OWNER), ErrorCode.EMAIL_ALREADY_CONFIRMED);

        assertThat(registration.queuedLetters.letters()).isEmpty();
        assertThat(registration.links.rows).isEmpty();
    }

    @Test
    void theLinkWorksForADayAndNotLonger() {
        AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        confirmation.sendLetterTo(anna);
        String value = TestLinks.valueFrom(theOnlyLetter());
        clock.advance(Duration.ofHours(24));

        assertRefused(() -> confirmation.confirm(value), ErrorCode.LINK_EXPIRED);
        assertThat(anna.isEmailConfirmed()).isFalse();
    }

    @Test
    void withoutTheAddressOfTheFrontEndNoLetterIsWrittenAndNoLinkIsMade() {
        EmailConfirmation withoutTheAddress = registration.emailConfirmation(
                clock, new LinkSettings("", TestLinks.EMAIL_CONFIRMATION_LIFETIME, TestLinks.PASSWORD_RESET_LIFETIME));
        AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

        withoutTheAddress.sendLetterTo(anna);

        assertThat(registration.queuedLetters.letters()).isEmpty();
        assertThat(registration.links.rows).isEmpty();
    }

    @Test
    void aLetterSentAgainBringsANewLinkAndClosesTheEarlierOne() {
        AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        confirmation.sendLetterTo(anna);

        confirmation.sendAgain(TestRegistration.ID_OF_THE_OWNER);

        List<Mail> letters = registration.queuedLetters.letters();
        assertThat(letters).hasSize(2);
        assertRefused(() -> confirmation.confirm(TestLinks.valueFrom(letters.get(0))), ErrorCode.LINK_USED);
        confirmation.confirm(TestLinks.valueFrom(letters.get(1)));
        assertThat(anna.isEmailConfirmed()).isTrue();
    }

    @Test
    void anAccountWithAConfirmedAddressGetsNoLetterAgain() {
        AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        anna.confirmEmail(TestRegistration.NOW);

        assertRefused(
                () -> confirmation.sendAgain(TestRegistration.ID_OF_THE_OWNER), ErrorCode.EMAIL_ALREADY_CONFIRMED);
        assertThat(registration.queuedLetters.letters()).isEmpty();
    }

    @Test
    void theFourthRequestForALetterInARowIsPausedForAMinute() {
        registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        confirmation.sendAgain(TestRegistration.ID_OF_THE_OWNER);
        confirmation.sendAgain(TestRegistration.ID_OF_THE_OWNER);
        confirmation.sendAgain(TestRegistration.ID_OF_THE_OWNER);

        assertThatThrownBy(() -> confirmation.sendAgain(TestRegistration.ID_OF_THE_OWNER))
                .isInstanceOfSatisfying(RefusalException.class, refusal -> {
                    assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS);
                    assertThat(refusal.getRetryAfter()).isEqualTo(Duration.ofSeconds(60));
                });
        assertThat(registration.queuedLetters.letters()).hasSize(3);
    }

    @Test
    void afterThePauseALetterIsSentAgain() {
        registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        confirmation.sendAgain(TestRegistration.ID_OF_THE_OWNER);
        confirmation.sendAgain(TestRegistration.ID_OF_THE_OWNER);
        confirmation.sendAgain(TestRegistration.ID_OF_THE_OWNER);
        clock.advance(Duration.ofSeconds(60));

        confirmation.sendAgain(TestRegistration.ID_OF_THE_OWNER);

        assertThat(registration.queuedLetters.letters()).hasSize(4);
    }

    @Test
    void aSessionWhoseAccountIsGoneIsNotSignedInAnyMore() {
        long noSuchUser = 999;

        assertRefused(() -> confirmation.sendAgain(noSuchUser), ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void registrationHandsOverTheLetterWithTheLinkForTheNewAccount() {
        registration
                .service()
                .register(TestRegistration.validForm().toCommand(), TestRegistration.NO_FAULTS_OF_THE_FORM);

        Mail letter = theOnlyLetter();
        assertThat(letter.to()).isEqualTo("anna.learner@example.com");
        assertThat(letter.subject()).isEqualTo(TestMailTexts.RUSSIAN_SUBJECT_OF_EMAIL_CONFIRMATION);
        assertThat(registration.savedUsers.get(0).isEmailConfirmed()).isFalse();
        confirmation.confirm(TestLinks.valueFrom(letter));
        assertThat(registration.savedUsers.get(0).isEmailConfirmed()).isTrue();
    }

    @Test
    void aRegistrationWhoseAddressIsConfirmedBeforeItsLetterIsGivenEndsAsASuccessWithoutTheLetter() {
        // The account is saved before its letter: a letter asked for at that moment may be confirmed in between.
        registration.links.accountsById = id -> {
            AppUser saved = registration.savedUsers.get(0);
            saved.confirmEmail(TestRegistration.NOW);
            return Optional.of(saved);
        };

        SessionStart start = registration
                .service()
                .register(TestRegistration.validForm().toCommand(), TestRegistration.NO_FAULTS_OF_THE_FORM);

        assertThat(start.user().email()).isEqualTo("anna.learner@example.com");
        assertThat(registration.savedUsers.get(0).isEmailConfirmed()).isTrue();
        assertThat(registration.queuedLetters.letters()).isEmpty();
        assertThat(registration.links.rows).isEmpty();
    }

    // The account as a request read it before the change the test makes next: a copy the change does not reach.
    private static AppUser copyOf(AppUser account) {
        AppUser copy = new AppUser(
                account.getEmail(),
                account.getPasswordHash(),
                TestRegistration.ID_OF_LITHUANIA,
                AgeGroup.ADULT,
                RegistrationRole.LEARNER,
                TestRegistration.ID_OF_RUSSIAN,
                TestRegistration.NOW,
                "Europe/Vilnius",
                null);
        ReflectionTestUtils.setField(copy, "id", account.getId());
        return copy;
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
}
