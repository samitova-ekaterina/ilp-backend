package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.Consent;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AccountsTest {

    private static final String EMAIL = "anna.learner@example.com";

    // The correction of an address with nothing else to do in the same operation.
    private static final Consumer<AppUser> NOTHING_ELSE = user -> {};

    private final TestClock clock = new TestClock(TestRegistration.NOW);

    private final TestRegistration registration = new TestRegistration();

    private final Accounts accounts = registration.accounts(clock);

    private final AppUser owner = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    // The mark a session of the owner keeps: it was let in by the password and the address the owner has now.
    private final String session = SignInMark.of(owner);

    @Test
    void anAccountIsFoundByItsNumberAndByItsAddress() {
        assertThat(accounts.findById(TestRegistration.ID_OF_THE_OWNER)).containsSame(owner);
        assertThat(accounts.findByEmail(EMAIL)).containsSame(owner);
        assertThat(accounts.findById(999L)).isEmpty();
    }

    @Test
    void aPersonUnder18IsMovedToTheAdultsAndTheStatisticsConsentIsWithdrawnAtThatMoment() {
        ReflectionTestUtils.setField(owner, "ageGroup", AgeGroup.FROM_14_TO_17);
        ReflectionTestUtils.setField(owner, "adultFrom", LocalDate.of(2026, 12, 1));

        accounts.moveToAdults(TestRegistration.ID_OF_THE_OWNER);

        assertThat(owner.getAgeGroup()).isEqualTo(AgeGroup.ADULT);
        assertThat(owner.getAdultFrom()).isNull();
        assertThat(owner.isStatisticsConsentQuestionPending()).isTrue();
        assertThat(registration.withdrawnConsents).containsExactly(EMAIL + ", STATISTICS, " + TestRegistration.NOW);
    }

    @Test
    void aSecondMoveOfTheSamePersonChangesNothingSoAnAnsweredQuestionIsNotAskedAgain() {
        // An adult already: another request has moved the person, and the question has been answered since.
        accounts.moveToAdults(TestRegistration.ID_OF_THE_OWNER);

        assertThat(owner.isStatisticsConsentQuestionPending()).isFalse();
        assertThat(registration.withdrawnConsents).isEmpty();
    }

    @Test
    void movingAnAccountThatIsGoneIsNotAnError() {
        accounts.moveToAdults(999L);

        assertThat(registration.withdrawnConsents).isEmpty();
    }

    @Test
    void theMomentsOfTheChangesAreReadOnlyAfterTheRowIsLocked() {
        // How many locks there were each time the time was read: a moment read before the wait would be stale.
        List<Integer> locksAtEachReading = new ArrayList<>();
        clock.onEachReading(() -> locksAtEachReading.add(registration.lockedUsers.size()));
        ReflectionTestUtils.setField(owner, "adultFrom", LocalDate.of(2026, 12, 1));

        accounts.answerAboutStatistics(
                TestRegistration.ID_OF_THE_OWNER, session, true, TestRegistration.ID_OF_THE_POLICY);
        accounts.moveToAdults(TestRegistration.ID_OF_THE_OWNER);

        assertThat(locksAtEachReading).containsExactly(1, 2);
    }

    @Test
    void aConsentGivenAndThenWithdrawnAtAMoveCarriesTheMomentsOfTheClockAsTheyWereRead() {
        ReflectionTestUtils.setField(owner, "adultFrom", LocalDate.of(2026, 12, 1));
        accounts.answerAboutStatistics(
                TestRegistration.ID_OF_THE_OWNER, session, true, TestRegistration.ID_OF_THE_POLICY);
        clock.advance(Duration.ofMinutes(5));

        accounts.moveToAdults(TestRegistration.ID_OF_THE_OWNER);

        Consent given = registration.savedConsents.get(0);
        assertThat(ReflectionTestUtils.getField(given, "givenAt")).isEqualTo(TestRegistration.NOW);
        assertThat(ReflectionTestUtils.getField(given, "withdrawnAt"))
                .isEqualTo(TestRegistration.NOW.plus(Duration.ofMinutes(5)));
    }

    @Test
    void theHashOfThePasswordIsReplacedForTheAccountWithTheNumberWhateverItsAddressIsNow() {
        AppUser other = registration.anotherAccount("boris@example.com");
        String hashOfTheOther = other.getPasswordHash();
        ReflectionTestUtils.setField(owner, "email", "anna.corrected@example.com");

        Optional<AppUser> replaced =
                accounts.replacePasswordHash(TestRegistration.ID_OF_THE_OWNER, owner.getPasswordHash(), "another-hash");
        Optional<AppUser> replacedForNobody = accounts.replacePasswordHash(999L, hashOfTheOther, "a-hash-for-nobody");

        assertThat(replaced).containsSame(owner);
        assertThat(replacedForNobody).isEmpty();
        assertThat(owner.getPasswordHash()).isEqualTo("another-hash");
        assertThat(other.getPasswordHash()).isEqualTo(hashOfTheOther);
    }

    @Test
    void theHashOfThePasswordIsNotReplacedWhenTheAccountNoLongerHasTheHashThatWasChecked() {
        String checked = owner.getPasswordHash();
        owner.changePasswordHash("a-hash-set-in-the-meantime");

        Optional<AppUser> replaced =
                accounts.replacePasswordHash(TestRegistration.ID_OF_THE_OWNER, checked, "another-hash");

        assertThat(replaced).isEmpty();
        assertThat(owner.getPasswordHash()).isEqualTo("a-hash-set-in-the-meantime");
        // The hash is compared under the lock: a comparison before it could miss a change made a moment later.
        assertThat(registration.lockedUsers).containsExactly(TestRegistration.ID_OF_THE_OWNER);
    }

    @Test
    void everyOperationThatChangesAnAccountLocksItsRowFirstAndReadingLocksNothing() {
        long id = TestRegistration.ID_OF_THE_OWNER;

        accounts.findById(id);
        accounts.findByEmail(EMAIL);
        accounts.hasStatisticsConsent(owner);
        accounts.displayNamesOf(List.of(id));
        assertThat(registration.lockedUsers).isEmpty();

        accounts.changeProfile(id, session, "Anna", null, null);
        accounts.displayNameAfter(id, session, "Anna Petrova");
        accounts.startTeaching(id, session);
        accounts.startLearning(id, session);
        accounts.answerAboutStatistics(id, session, false, TestRegistration.ID_OF_THE_POLICY);
        accounts.correctEmail(id, session, "anna.right@example.com", NOTHING_ELSE);
        accounts.changePassword(id, SignInMark.of(owner), "another-hash");
        accounts.replacePasswordHash(id, owner.getPasswordHash(), "a-stronger-hash");
        accounts.moveToAdults(id);
        accounts.confirmEmail(id);
        accounts.setPasswordByLink(id, "a-hash-set-by-a-link");

        assertThat(registration.lockedUsers).containsExactly(id, id, id, id, id, id, id, id, id, id, id);
    }

    @Test
    void anAddressIsConfirmedAtTheMomentReadAfterItsRowIsLocked() {
        List<Integer> locksAtEachReading = new ArrayList<>();
        clock.onEachReading(() -> locksAtEachReading.add(registration.lockedUsers.size()));
        clock.advance(Duration.ofMinutes(10));

        accounts.confirmEmail(TestRegistration.ID_OF_THE_OWNER);

        assertThat(ReflectionTestUtils.getField(owner, "emailConfirmedAt"))
                .isEqualTo(TestRegistration.NOW.plus(Duration.ofMinutes(10)));
        assertThat(locksAtEachReading).containsExactly(1);
    }

    @Test
    void anAddressConfirmedEarlierKeepsTheMomentOfItsFirstConfirmation() {
        owner.confirmEmail(TestRegistration.NOW);
        clock.advance(Duration.ofHours(1));

        accounts.confirmEmail(TestRegistration.ID_OF_THE_OWNER);

        assertThat(ReflectionTestUtils.getField(owner, "emailConfirmedAt")).isEqualTo(TestRegistration.NOW);
    }

    @Test
    void aLinkFromALetterSetsThePasswordWithoutASessionOrAnEarlierHash() {
        AppUser other = registration.anotherAccount("boris@example.com");
        String hashOfTheOther = other.getPasswordHash();

        accounts.setPasswordByLink(TestRegistration.ID_OF_THE_OWNER, "a-hash-set-by-a-link");

        assertThat(owner.getPasswordHash()).isEqualTo("a-hash-set-by-a-link");
        assertThat(other.getPasswordHash()).isEqualTo(hashOfTheOther);
        assertThat(registration.lockedUsers).containsExactly(TestRegistration.ID_OF_THE_OWNER);
    }

    @Test
    void aLinkOfAnAccountThatIsGoneChangesNothingAndIsNotAnError() {
        String hashNow = owner.getPasswordHash();

        accounts.confirmEmail(999L);
        accounts.setPasswordByLink(999L, "a-hash-for-nobody");

        assertThat(owner.isEmailConfirmed()).isFalse();
        assertThat(owner.getPasswordHash()).isEqualTo(hashNow);
        assertThat(registration.lockedUsers).containsExactly(999L, 999L);
    }

    @Test
    void thePasswordOfTheSessionIsReplacedAndTheAccountIsReturnedAsItIsNow() {
        AppUser changed = accounts.changePassword(TestRegistration.ID_OF_THE_OWNER, session, "another-hash");

        assertThat(changed).isSameAs(owner);
        assertThat(owner.getPasswordHash()).isEqualTo("another-hash");
    }

    @Test
    void aChangeAskedForInASessionLetInByAPasswordTheAccountNoLongerHasChangesNothing() {
        List<String> handedOver = new ArrayList<>();
        owner.changePasswordHash("a-hash-set-in-the-meantime");

        assertEveryChangeOfTheSessionIsRefused(handedOver);

        assertThat(owner.getPasswordHash()).isEqualTo("a-hash-set-in-the-meantime");
    }

    @Test
    void aChangeAskedForInASessionLetInByAnAddressTheAccountNoLongerHasChangesNothing() {
        List<String> handedOver = new ArrayList<>();
        ReflectionTestUtils.setField(owner, "email", "anna.corrected@example.com");

        assertEveryChangeOfTheSessionIsRefused(handedOver);

        assertThat(owner.getEmail()).isEqualTo("anna.corrected@example.com");
    }

    @Test
    void anAccountThatIsGoneHasNothingToChange() {
        assertRefused(() -> accounts.changeProfile(999L, session, "Anna", null, null), ErrorCode.UNAUTHENTICATED);
        assertRefused(() -> accounts.displayNameAfter(999L, session, "Anna"), ErrorCode.UNAUTHENTICATED);
        assertRefused(() -> accounts.startTeaching(999L, session), ErrorCode.UNAUTHENTICATED);
        assertRefused(() -> accounts.startLearning(999L, session), ErrorCode.UNAUTHENTICATED);
        assertRefused(
                () -> accounts.answerAboutStatistics(999L, session, true, TestRegistration.ID_OF_THE_POLICY),
                ErrorCode.UNAUTHENTICATED);
        assertRefused(() -> accounts.changePassword(999L, session, "another-hash"), ErrorCode.UNAUTHENTICATED);
        assertRefused(
                () -> accounts.correctEmail(999L, session, "anna.right@example.com", NOTHING_ELSE),
                ErrorCode.UNAUTHENTICATED);
        assertThat(registration.savedConsents).isEmpty();
    }

    @Test
    void whatIsHandedOverIsDoneForTheAccountBeforeItsAddressIsReplacedAndNotAtAllWhenTheCorrectionIsRefused() {
        List<String> addressesAtThatMoment = new ArrayList<>();
        Consumer<AppUser> remember = user -> addressesAtThatMoment.add(user.getEmail());

        accounts.correctEmail(TestRegistration.ID_OF_THE_OWNER, session, "anna.right@example.com", remember);

        assertThat(addressesAtThatMoment).containsExactly(EMAIL);

        owner.confirmEmail(TestRegistration.NOW);
        // The session goes on with the mark of the corrected address, as the controller keeps it.
        String goesOn = SignInMark.of(owner);
        assertRefused(
                () -> accounts.correctEmail(
                        TestRegistration.ID_OF_THE_OWNER, goesOn, "anna.other@example.com", remember),
                ErrorCode.EMAIL_ALREADY_CONFIRMED);
        assertThat(addressesAtThatMoment).hasSize(1);
    }

    @Test
    void anAddressThatIsNotConfirmedIsReplacedByTheCorrectedOne() {
        AppUser corrected = accounts.correctEmail(
                TestRegistration.ID_OF_THE_OWNER, session, "anna.right@example.com", NOTHING_ELSE);

        assertThat(corrected).isSameAs(owner);
        assertThat(owner.getEmail()).isEqualTo("anna.right@example.com");
    }

    @Test
    void anAddressConfirmedInTheMeantimeIsNotReplaced() {
        owner.confirmEmail(TestRegistration.NOW);

        assertRefused(
                () -> accounts.correctEmail(
                        TestRegistration.ID_OF_THE_OWNER, session, "anna.right@example.com", NOTHING_ELSE),
                ErrorCode.EMAIL_ALREADY_CONFIRMED);
        assertThat(owner.getEmail()).isEqualTo(EMAIL);
    }

    @Test
    void theAddressOfAnotherAccountIsNotTakenAndTheOwnOneMayBeNamedAgain() {
        registration.anotherAccount("boris@example.com");

        assertRefused(
                () -> accounts.correctEmail(
                        TestRegistration.ID_OF_THE_OWNER, session, "boris@example.com", NOTHING_ELSE),
                ErrorCode.EMAIL_TAKEN);
        assertThat(owner.getEmail()).isEqualTo(EMAIL);
        assertThat(accounts.correctEmail(TestRegistration.ID_OF_THE_OWNER, session, EMAIL, NOTHING_ELSE))
                .isSameAs(owner);
    }

    @Test
    void onlyWhatIsNamedChangesInTheProfile() {
        accounts.changeProfile(TestRegistration.ID_OF_THE_OWNER, session, "Anna", null, null);

        assertThat(owner.getDisplayName()).isEqualTo("Anna");
        assertThat(owner.getInterfaceLanguageId()).isEqualTo(TestRegistration.ID_OF_RUSSIAN);
        assertThat(owner.getTimeZone()).isEqualTo("Europe/Vilnius");

        accounts.changeProfile(TestRegistration.ID_OF_THE_OWNER, session, null, 1L, "Europe/Warsaw");

        assertThat(owner.getDisplayName()).isEqualTo("Anna");
        assertThat(owner.getInterfaceLanguageId()).isEqualTo(1L);
        assertThat(owner.getTimeZone()).isEqualTo("Europe/Warsaw");
    }

    @Test
    void aNameSentInAnOperationReplacesTheOneOfTheAccountAndTheAnswerIsTheNameTheAccountHasNow() {
        long id = TestRegistration.ID_OF_THE_OWNER;

        assertThat(accounts.displayNameAfter(id, session, null)).isNull();
        assertThat(accounts.displayNameAfter(id, session, "Anna Petrova")).isEqualTo("Anna Petrova");
        assertThat(owner.getDisplayName()).isEqualTo("Anna Petrova");
        assertThat(accounts.displayNameAfter(id, session, null)).isEqualTo("Anna Petrova");
        assertThat(owner.getDisplayName()).isEqualTo("Anna Petrova");
        assertThat(registration.lockedUsers).containsExactly(id, id, id);
    }

    @Test
    void anAdultBeginsToTeachAndAPersonUnder18MayNot() {
        assertThat(accounts.startTeaching(TestRegistration.ID_OF_THE_OWNER, session))
                .isSameAs(owner);
        assertThat(owner.isTeaches()).isTrue();

        AppUser minor = registration.anotherAccount("mia@example.com");
        ReflectionTestUtils.setField(minor, "ageGroup", AgeGroup.FROM_14_TO_17);
        assertRefused(
                () -> accounts.startTeaching(TestRegistration.ID_OF_ANOTHER_ACCOUNT, SignInMark.of(minor)),
                ErrorCode.FORBIDDEN);
        assertThat(minor.isTeaches()).isFalse();
    }

    @Test
    void aPersonBeginsToLearnOnceAndTheAnswerIsEmptyWhenTheAccountLearnsAlready() {
        ReflectionTestUtils.setField(owner, "learns", false);

        assertThat(accounts.startLearning(TestRegistration.ID_OF_THE_OWNER, session))
                .containsSame(owner);
        assertThat(owner.isLearns()).isTrue();
        assertThat(accounts.startLearning(TestRegistration.ID_OF_THE_OWNER, session))
                .isEmpty();
        assertThat(owner.isLearns()).isTrue();
    }

    @Test
    void theNamesOfSeveralAccountsAreReadAtOnceAndAnAccountThatIsGoneIsLeftOut() {
        owner.changeDisplayName("Anna");
        registration.anotherAccount("boris@example.com");

        Map<Long, String> names = accounts.displayNamesOf(
                List.of(TestRegistration.ID_OF_THE_OWNER, TestRegistration.ID_OF_ANOTHER_ACCOUNT, 999L));

        assertThat(names)
                .containsOnly(
                        entry(TestRegistration.ID_OF_THE_OWNER, "Anna"),
                        entry(TestRegistration.ID_OF_ANOTHER_ACCOUNT, null));
    }

    // The seven changes asked for in a session, each with the mark the session was let in by before the change above.
    private void assertEveryChangeOfTheSessionIsRefused(List<String> handedOver) {
        long id = TestRegistration.ID_OF_THE_OWNER;
        String hashNow = owner.getPasswordHash();
        ReflectionTestUtils.setField(owner, "learns", false);

        assertRefused(
                () -> accounts.changeProfile(id, session, "Anna", 1L, "Europe/Warsaw"), ErrorCode.UNAUTHENTICATED);
        assertRefused(() -> accounts.displayNameAfter(id, session, "Anna"), ErrorCode.UNAUTHENTICATED);
        assertRefused(() -> accounts.startTeaching(id, session), ErrorCode.UNAUTHENTICATED);
        assertRefused(() -> accounts.startLearning(id, session), ErrorCode.UNAUTHENTICATED);
        assertRefused(
                () -> accounts.answerAboutStatistics(id, session, true, TestRegistration.ID_OF_THE_POLICY),
                ErrorCode.UNAUTHENTICATED);
        assertRefused(() -> accounts.changePassword(id, session, "another-hash"), ErrorCode.UNAUTHENTICATED);
        assertRefused(
                () -> accounts.correctEmail(id, session, "anna.right@example.com", user -> handedOver.add("handed")),
                ErrorCode.UNAUTHENTICATED);

        assertThat(owner.getDisplayName()).isNull();
        assertThat(owner.getInterfaceLanguageId()).isEqualTo(TestRegistration.ID_OF_RUSSIAN);
        assertThat(owner.getTimeZone()).isEqualTo("Europe/Vilnius");
        assertThat(owner.isTeaches()).isFalse();
        assertThat(owner.isLearns()).isFalse();
        assertThat(registration.savedConsents).isEmpty();
        assertThat(owner.getPasswordHash()).isEqualTo(hashNow);
        assertThat(handedOver).isEmpty();
        // The mark is compared under the lock: a comparison before it could miss a change made a moment later.
        assertThat(registration.lockedUsers).containsExactly(id, id, id, id, id, id, id);
    }

    private static void assertRefused(Runnable action, ErrorCode reason) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(reason));
    }
}
