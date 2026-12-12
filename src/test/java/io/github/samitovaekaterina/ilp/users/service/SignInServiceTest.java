package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.TestRegistration.MarkingEncoder;
import io.github.samitovaekaterina.ilp.users.TestSignIn;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.RegistrationRole;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class SignInServiceTest {

    private static final String EMAIL = "anna.learner@example.com";

    private static final String PASSWORD = TestRegistration.PASSWORD_OF_THE_OWNER;

    // What a new password set through a letter leaves in the account while a sign-in is still being checked.
    private static final String HASH_SET_BY_A_LETTER = MarkingEncoder.CURRENT + "a password set by a letter";

    private final TestSignIn signIn = new TestSignIn();

    private final SignInService service = signIn.service();

    private AppUser owner;

    @BeforeEach
    void anAccountExists() {
        owner = signIn.registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
    }

    @Test
    void theRightAddressAndPasswordSignTheOwnerInAsALearner() {
        SignedInUser signedIn = service.signIn(EMAIL, PASSWORD).user();

        assertThat(signedIn).isEqualTo(new SignedInUser(TestRegistration.ID_OF_THE_OWNER, EMAIL, Set.of(Role.LEARNER)));
    }

    @Test
    void theAddressFitsInAnyCaseOfItsLettersAndWithSpacesAround() {
        SignedInUser signedIn =
                service.signIn("  Anna.Learner@EXAMPLE.com ", PASSWORD).user();

        assertThat(signedIn.email()).isEqualTo(EMAIL);
    }

    @Test
    void aLearnerWhoHasBegunToTeachIsSignedInWithBothRoles() {
        ReflectionTestUtils.setField(owner, "teaches", true);

        assertThat(service.signIn(EMAIL, PASSWORD).user().roles())
                .containsExactlyInAnyOrder(Role.TEACHER, Role.LEARNER);
    }

    @Test
    void whoRegisteredAsATeacherIsSignedInAsATeacherOnly() {
        ReflectionTestUtils.setField(owner, "registrationRole", RegistrationRole.TEACHER);
        ReflectionTestUtils.setField(owner, "teaches", true);
        ReflectionTestUtils.setField(owner, "learns", false);

        assertThat(service.signIn(EMAIL, PASSWORD).user().roles()).containsExactly(Role.TEACHER);
    }

    @Test
    void aTeacherWhoHasBegunToLearnIsSignedInWithBothRoles() {
        // The roles follow the marks of the account, not the role chosen at registration.
        ReflectionTestUtils.setField(owner, "registrationRole", RegistrationRole.TEACHER);
        ReflectionTestUtils.setField(owner, "teaches", true);
        ReflectionTestUtils.setField(owner, "learns", true);

        assertThat(service.signIn(EMAIL, PASSWORD).user().roles())
                .containsExactlyInAnyOrder(Role.TEACHER, Role.LEARNER);
    }

    @Test
    void aWrongPasswordIsRefusedWithoutATimeToWait() {
        assertRefused(EMAIL, "another password of enough length", ErrorCode.INVALID_CREDENTIALS, null);
    }

    @Test
    void anAddressWithoutAnAccountGetsTheSameRefusalAsAWrongPassword() {
        assertRefused("nobody@example.com", PASSWORD, ErrorCode.INVALID_CREDENTIALS, null);
    }

    @Test
    void thePasswordForAnAddressWithoutAnAccountIsStillCheckedAgainstAHash() {
        assertRefused("nobody@example.com", PASSWORD, ErrorCode.INVALID_CREDENTIALS, null);

        // One check, as for a wrong password: the time of the answer does not tell that the account is missing.
        assertThat(signIn.registration.encoder.checkedAgainst).hasSize(1);
        assertThat(signIn.registration.encoder.checkedAgainst.get(0)).startsWith(MarkingEncoder.CURRENT);
    }

    @Test
    void afterThreeWrongPasswordsTheNextAttemptIsToldToWaitEvenWithTheRightPassword() {
        failTimes(EMAIL, 3);

        assertRefused(EMAIL, PASSWORD, ErrorCode.TOO_MANY_ATTEMPTS, Duration.ofSeconds(60));
    }

    @Test
    void duringAPauseThePasswordIsNotCheckedAtAll() {
        failTimes(EMAIL, 3);
        signIn.registration.encoder.checkedAgainst.clear();

        assertRefused(EMAIL, PASSWORD, ErrorCode.TOO_MANY_ATTEMPTS, Duration.ofSeconds(60));

        assertThat(signIn.registration.encoder.checkedAgainst).isEmpty();
    }

    @Test
    void whenThePauseIsOverTheRightPasswordSignsIn() {
        failTimes(EMAIL, 3);
        signIn.clock.advance(Duration.ofSeconds(60));

        assertThat(service.signIn(EMAIL, PASSWORD).user().id()).isEqualTo(TestRegistration.ID_OF_THE_OWNER);
    }

    @Test
    void attemptsAreCountedForAnAddressWithoutAnAccountToo() {
        failTimes("nobody@example.com", 3);

        assertRefused("nobody@example.com", PASSWORD, ErrorCode.TOO_MANY_ATTEMPTS, Duration.ofSeconds(60));
    }

    @Test
    void theSameAddressInAnotherCaseSharesOneCount() {
        failTimes(EMAIL, 2);
        failTimes("ANNA.LEARNER@example.com", 1);

        assertRefused(EMAIL, PASSWORD, ErrorCode.TOO_MANY_ATTEMPTS, Duration.ofSeconds(60));
    }

    @Test
    void aSuccessfulSignInStartsTheCountAnew() {
        failTimes(EMAIL, 2);

        service.signIn(EMAIL, PASSWORD);

        assertThat(signIn.registration.attempts.rows).isEmpty();
        // Three more failures pass without a pause: the two before the success are forgotten.
        failTimes(EMAIL, 3);
    }

    @Test
    void aHashMadeWithWeakerSettingsIsReplacedAtASuccessfulSignIn() {
        ReflectionTestUtils.setField(owner, "passwordHash", MarkingEncoder.OLD + PASSWORD);

        service.signIn(EMAIL, PASSWORD);

        assertThat(owner.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + PASSWORD);
    }

    @Test
    void theSessionBeginsWithTheMarkOfTheHashThePasswordFitted() {
        assertThat(service.signIn(EMAIL, PASSWORD).signInMark())
                .isEqualTo(SignInMark.of(MarkingEncoder.CURRENT + PASSWORD, EMAIL));
    }

    @Test
    void whenThePasswordIsReplacedDuringTheCheckTheSessionBeginsWithTheMarkOfTheOldOne() {
        signIn.registration.encoder.duringTheCheck = () -> owner.changePasswordHash(HASH_SET_BY_A_LETTER);

        String mark = service.signIn(EMAIL, PASSWORD).signInMark();

        // With the mark of the new password the session would go on although the old password let the person in.
        assertThat(mark)
                .isEqualTo(SignInMark.of(MarkingEncoder.CURRENT + PASSWORD, EMAIL))
                .isNotEqualTo(SignInMark.of(owner));
    }

    @Test
    void afterAHashIsReplacedByAStrongerOneTheSessionBeginsWithTheMarkOfTheStrongerOne() {
        ReflectionTestUtils.setField(owner, "passwordHash", MarkingEncoder.OLD + PASSWORD);

        assertThat(service.signIn(EMAIL, PASSWORD).signInMark())
                .isEqualTo(SignInMark.of(MarkingEncoder.CURRENT + PASSWORD, EMAIL))
                .isEqualTo(SignInMark.of(owner));
    }

    @Test
    void aStrongerHashOfTheOldPasswordIsNotWrittenOverAPasswordReplacedDuringTheCheckAndTheSignInIsRefused() {
        ReflectionTestUtils.setField(owner, "passwordHash", MarkingEncoder.OLD + PASSWORD);
        signIn.registration.encoder.duringTheCheck = () -> owner.changePasswordHash(HASH_SET_BY_A_LETTER);

        // The typed password fitted the hash of the moment before: it does not fit the account as it is now.
        assertRefused(EMAIL, PASSWORD, ErrorCode.INVALID_CREDENTIALS, null);

        assertThat(owner.getPasswordHash()).isEqualTo(HASH_SET_BY_A_LETTER);
    }

    @Test
    void whenAnotherSignInHasSavedAStrongerHashOfTheSamePasswordThisSignInFitsItAndItsSessionGoesOn() {
        ReflectionTestUtils.setField(owner, "passwordHash", MarkingEncoder.OLD + PASSWORD);
        String savedByTheOther = MarkingEncoder.CURRENT + PASSWORD;
        signIn.registration.encoder.duringTheCheck = () -> owner.changePasswordHash(savedByTheOther);

        String mark = service.signIn(EMAIL, PASSWORD).signInMark();

        assertThat(owner.getPasswordHash()).isEqualTo(savedByTheOther);
        // With the mark of the weaker hash the next request would be refused although this sign-in was right.
        assertThat(mark).isEqualTo(SignInMark.of(owner));
    }

    @Test
    void aHashMadeWithWeakerSettingsStaysAfterAWrongPassword() {
        ReflectionTestUtils.setField(owner, "passwordHash", MarkingEncoder.OLD + PASSWORD);

        assertRefused(EMAIL, "another password of enough length", ErrorCode.INVALID_CREDENTIALS, null);

        assertThat(owner.getPasswordHash()).isEqualTo(MarkingEncoder.OLD + PASSWORD);
    }

    @Test
    void aHashMadeWithTheCurrentSettingsIsNotMadeAgain() {
        service.signIn(EMAIL, PASSWORD);

        assertThat(signIn.registration.encoder.encoded).doesNotContain(PASSWORD);
        assertThat(owner.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + PASSWORD);
    }

    @Test
    void aPasswordLongerThanAnyAcceptedOneIsRefusedAsInputWithoutTheSlowCheckAndIsCountedAsAnAttempt() {
        String tooLong = "a".repeat(129);

        assertThatThrownBy(() -> service.signIn(EMAIL, tooLong))
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal ->
                                assertThat(refusal.getViolations()).containsExactly(new Violation("password", "size")));
        assertThat(signIn.registration.encoder.checkedAgainst).isEmpty();
        assertThat(signIn.registration.attempts.rows).hasSize(1);
        assertThat(signIn.registration.attempts.rows.get(0).getFailures()).isEqualTo(1);
    }

    @Test
    void duringAPauseAPasswordOfAnyLengthIsToldToWait() {
        failTimes(EMAIL, 3);

        assertRefused(EMAIL, "a".repeat(129), ErrorCode.TOO_MANY_ATTEMPTS, Duration.ofSeconds(60));
    }

    @Test
    void theLongestAcceptedPasswordIsCheckedAsAPasswordAlsoWhenItsCharactersTakeTwoUnitsEach() {
        // 128 characters as a person sees them, 256 units as Java stores them.
        String longest = "\uD83C\uDF3F".repeat(128);

        assertRefused(EMAIL, longest, ErrorCode.INVALID_CREDENTIALS, null);
    }

    // The clock of these tests stands at 4 December 2026.
    @Test
    void aPersonWhoseDayOfComingOfAgeHasPassedBecomesAnAdultAtSignIn() {
        under18UntilThe(LocalDate.of(2026, 12, 1));

        service.signIn(EMAIL, PASSWORD);

        assertThat(owner.getAgeGroup()).isEqualTo(AgeGroup.ADULT);
        assertThat(owner.getAdultFrom()).isNull();
    }

    @Test
    void theMoveHappensOnTheDayItselfAndNotADayEarlier() {
        under18UntilThe(LocalDate.of(2026, 12, 4));
        service.signIn(EMAIL, PASSWORD);
        assertThat(owner.getAgeGroup()).isEqualTo(AgeGroup.ADULT);

        under18UntilThe(LocalDate.of(2026, 12, 5));
        service.signIn(EMAIL, PASSWORD);
        assertThat(owner.getAgeGroup()).isEqualTo(AgeGroup.FROM_14_TO_17);
        assertThat(owner.getAdultFrom()).isEqualTo(LocalDate.of(2026, 12, 5));
    }

    @Test
    void atTheMoveTheStatisticsConsentIsWithdrawnAndTheQuestionAboutItWaitsForAnAnswer() {
        under18UntilThe(LocalDate.of(2026, 12, 1));

        service.signIn(EMAIL, PASSWORD);

        assertThat(owner.isStatisticsConsentQuestionPending()).isTrue();
        assertThat(signIn.registration.withdrawnConsents)
                .containsExactly(EMAIL + ", STATISTICS, " + TestRegistration.NOW);
    }

    @Test
    void anAdultIsNotMovedAndIsAskedNothing() {
        service.signIn(EMAIL, PASSWORD);

        assertThat(owner.getAgeGroup()).isEqualTo(AgeGroup.ADULT);
        assertThat(owner.isStatisticsConsentQuestionPending()).isFalse();
        assertThat(signIn.registration.withdrawnConsents).isEmpty();
    }

    @Test
    void aRefusedSignInMovesNobody() {
        under18UntilThe(LocalDate.of(2026, 12, 1));

        assertRefused(EMAIL, "another password of enough length", ErrorCode.INVALID_CREDENTIALS, null);

        assertThat(owner.getAgeGroup()).isEqualTo(AgeGroup.FROM_14_TO_17);
        assertThat(signIn.registration.withdrawnConsents).isEmpty();
    }

    private void under18UntilThe(LocalDate adultFrom) {
        ReflectionTestUtils.setField(owner, "ageGroup", AgeGroup.FROM_14_TO_17);
        ReflectionTestUtils.setField(owner, "adultFrom", adultFrom);
    }

    private void failTimes(String email, int times) {
        for (int time = 0; time < times; time++) {
            assertRefused(email, "another password of enough length", ErrorCode.INVALID_CREDENTIALS, null);
        }
    }

    private void assertRefused(String email, String password, ErrorCode reason, Duration timeToWait) {
        assertThatThrownBy(() -> service.signIn(email, password))
                .isInstanceOfSatisfying(RefusalException.class, refusal -> {
                    assertThat(refusal.getErrorCode()).isEqualTo(reason);
                    assertThat(refusal.getRetryAfter()).isEqualTo(timeToWait);
                });
    }
}
