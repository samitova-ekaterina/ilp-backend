package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.TestRegistration.MarkingEncoder;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AccountsTest {

    private static final String EMAIL = "anna.learner@example.com";

    private final TestRegistration registration = new TestRegistration();

    private final Accounts accounts = registration.accounts();

    private final AppUser owner = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    // The hash the password of the owner is checked against before a change of the account.
    private static final String CHECKED = MarkingEncoder.CURRENT + TestRegistration.PASSWORD_OF_THE_OWNER;

    // The correction of an address with nothing else to do in the same operation.
    private static final Consumer<AppUser> NOTHING_ELSE = user -> {};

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

        accounts.moveToAdults(TestRegistration.ID_OF_THE_OWNER, TestRegistration.NOW);

        assertThat(owner.getAgeGroup()).isEqualTo(AgeGroup.ADULT);
        assertThat(owner.getAdultFrom()).isNull();
        assertThat(owner.isStatisticsConsentQuestionPending()).isTrue();
        assertThat(registration.withdrawnConsents).containsExactly(EMAIL + ", STATISTICS, " + TestRegistration.NOW);
    }

    @Test
    void aSecondMoveOfTheSamePersonChangesNothingSoAnAnsweredQuestionIsNotAskedAgain() {
        // An adult already: another request has moved the person, and the question has been answered since.
        accounts.moveToAdults(TestRegistration.ID_OF_THE_OWNER, TestRegistration.NOW);

        assertThat(owner.isStatisticsConsentQuestionPending()).isFalse();
        assertThat(registration.withdrawnConsents).isEmpty();
    }

    @Test
    void movingAnAccountThatIsGoneIsNotAnError() {
        accounts.moveToAdults(999L, TestRegistration.NOW);

        assertThat(registration.withdrawnConsents).isEmpty();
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
        assertThat(registration.lockedUsers).isEmpty();

        accounts.changeProfile(id, "Anna", null, null);
        accounts.startTeaching(id);
        accounts.answerAboutStatistics(id, false, TestRegistration.ID_OF_THE_POLICY, TestRegistration.NOW);
        accounts.replacePasswordHash(id, owner.getPasswordHash(), "another-hash");
        accounts.moveToAdults(id, TestRegistration.NOW);
        accounts.correctEmail(id, owner.getPasswordHash(), "anna.right@example.com", NOTHING_ELSE);

        assertThat(registration.lockedUsers).containsExactly(id, id, id, id, id, id);
    }

    @Test
    void whatIsHandedOverIsDoneForTheAccountBeforeItsAddressIsReplacedAndNotAtAllWhenTheCorrectionIsRefused() {
        List<String> addressesAtThatMoment = new ArrayList<>();
        Consumer<AppUser> remember = user -> addressesAtThatMoment.add(user.getEmail());

        accounts.correctEmail(TestRegistration.ID_OF_THE_OWNER, CHECKED, "anna.right@example.com", remember);

        assertThat(addressesAtThatMoment).containsExactly(EMAIL);

        owner.confirmEmail(TestRegistration.NOW);
        assertRefused(
                () -> accounts.correctEmail(
                        TestRegistration.ID_OF_THE_OWNER, CHECKED, "anna.other@example.com", remember),
                ErrorCode.EMAIL_ALREADY_CONFIRMED);
        assertThat(addressesAtThatMoment).hasSize(1);
    }

    @Test
    void anAddressThatIsNotConfirmedIsReplacedByTheCorrectedOne() {
        AppUser corrected = accounts.correctEmail(
                TestRegistration.ID_OF_THE_OWNER, CHECKED, "anna.right@example.com", NOTHING_ELSE);

        assertThat(corrected).isSameAs(owner);
        assertThat(owner.getEmail()).isEqualTo("anna.right@example.com");
    }

    @Test
    void anAddressConfirmedInTheMeantimeIsNotReplaced() {
        owner.confirmEmail(TestRegistration.NOW);

        assertRefused(
                () -> accounts.correctEmail(
                        TestRegistration.ID_OF_THE_OWNER, CHECKED, "anna.right@example.com", NOTHING_ELSE),
                ErrorCode.EMAIL_ALREADY_CONFIRMED);
        assertThat(owner.getEmail()).isEqualTo(EMAIL);
    }

    @Test
    void theAddressOfAnotherAccountIsNotTakenAndTheOwnOneMayBeNamedAgain() {
        registration.anotherAccount("boris@example.com");

        assertRefused(
                () -> accounts.correctEmail(
                        TestRegistration.ID_OF_THE_OWNER, CHECKED, "boris@example.com", NOTHING_ELSE),
                ErrorCode.EMAIL_TAKEN);
        assertThat(owner.getEmail()).isEqualTo(EMAIL);
        assertThat(accounts.correctEmail(TestRegistration.ID_OF_THE_OWNER, CHECKED, EMAIL, NOTHING_ELSE))
                .isSameAs(owner);
    }

    @Test
    void anAddressIsNotCorrectedWhenTheAccountNoLongerHasTheHashThatWasCheckedAndNothingElseIsDone() {
        List<String> handedOver = new ArrayList<>();
        owner.changePasswordHash("a-hash-set-in-the-meantime");

        assertRefused(
                () -> accounts.correctEmail(
                        TestRegistration.ID_OF_THE_OWNER,
                        CHECKED,
                        "anna.right@example.com",
                        user -> handedOver.add(user.getEmail())),
                ErrorCode.UNAUTHENTICATED);

        assertThat(owner.getEmail()).isEqualTo(EMAIL);
        assertThat(handedOver).isEmpty();
        // The hash is compared under the lock: a comparison before it could miss a change made a moment later.
        assertThat(registration.lockedUsers).containsExactly(TestRegistration.ID_OF_THE_OWNER);
    }

    @Test
    void anAccountThatIsGoneHasNoAddressToCorrect() {
        assertRefused(
                () -> accounts.correctEmail(999L, CHECKED, "anna.right@example.com", NOTHING_ELSE),
                ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void onlyWhatIsNamedChangesInTheProfile() {
        accounts.changeProfile(TestRegistration.ID_OF_THE_OWNER, "Anna", null, null);

        assertThat(owner.getDisplayName()).isEqualTo("Anna");
        assertThat(owner.getInterfaceLanguageId()).isEqualTo(TestRegistration.ID_OF_RUSSIAN);
        assertThat(owner.getTimeZone()).isEqualTo("Europe/Vilnius");

        accounts.changeProfile(TestRegistration.ID_OF_THE_OWNER, null, 1L, "Europe/Warsaw");

        assertThat(owner.getDisplayName()).isEqualTo("Anna");
        assertThat(owner.getInterfaceLanguageId()).isEqualTo(1L);
        assertThat(owner.getTimeZone()).isEqualTo("Europe/Warsaw");
    }

    @Test
    void anAdultBeginsToTeachAndAPersonUnder18MayNot() {
        assertThat(accounts.startTeaching(TestRegistration.ID_OF_THE_OWNER)).isSameAs(owner);
        assertThat(owner.isTeaches()).isTrue();

        AppUser minor = registration.anotherAccount("mia@example.com");
        ReflectionTestUtils.setField(minor, "ageGroup", AgeGroup.FROM_14_TO_17);
        assertRefused(() -> accounts.startTeaching(TestRegistration.ID_OF_ANOTHER_ACCOUNT), ErrorCode.FORBIDDEN);
        assertThat(minor.isTeaches()).isFalse();
    }

    @Test
    void anAccountThatIsGoneHasNothingToChange() {
        assertRefused(() -> accounts.changeProfile(999L, "Anna", null, null), ErrorCode.UNAUTHENTICATED);
        assertRefused(() -> accounts.startTeaching(999L), ErrorCode.UNAUTHENTICATED);
    }

    private static void assertRefused(Runnable action, ErrorCode reason) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(reason));
    }
}
