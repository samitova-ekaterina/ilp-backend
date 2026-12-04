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
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class SignInServiceTest {

    private static final String EMAIL = "anna.learner@example.com";

    private static final String PASSWORD = TestRegistration.PASSWORD_OF_THE_OWNER;

    private final TestSignIn signIn = new TestSignIn();

    private final SignInService service = signIn.service();

    private AppUser owner;

    @BeforeEach
    void anAccountExists() {
        owner = signIn.registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
    }

    @Test
    void theRightAddressAndPasswordSignTheOwnerInAsALearner() {
        SignedInUser signedIn = service.signIn(EMAIL, PASSWORD);

        assertThat(signedIn).isEqualTo(new SignedInUser(TestRegistration.ID_OF_THE_OWNER, EMAIL, Set.of(Role.LEARNER)));
    }

    @Test
    void theAddressFitsInAnyCaseOfItsLettersAndWithSpacesAround() {
        SignedInUser signedIn = service.signIn("  Anna.Learner@EXAMPLE.com ", PASSWORD);

        assertThat(signedIn.email()).isEqualTo(EMAIL);
    }

    @Test
    void whoTeachesIsSignedInAsATeacher() {
        ReflectionTestUtils.setField(owner, "teaches", true);

        assertThat(service.signIn(EMAIL, PASSWORD).roles()).containsExactly(Role.TEACHER);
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

        assertThat(service.signIn(EMAIL, PASSWORD).id()).isEqualTo(TestRegistration.ID_OF_THE_OWNER);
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
    void aPasswordLongerThanAnyAcceptedOneIsRefusedAsInputAndIsNotCountedAsAnAttempt() {
        String tooLong = "a".repeat(129);

        assertThatThrownBy(() -> service.signIn(EMAIL, tooLong))
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal ->
                                assertThat(refusal.getViolations()).containsExactly(new Violation("password", "size")));
        assertThat(signIn.registration.attempts.rows).isEmpty();
    }

    @Test
    void theLongestAcceptedPasswordIsCheckedAsAPasswordAlsoWhenItsCharactersTakeTwoUnitsEach() {
        // 128 characters as a person sees them, 256 units as Java stores them.
        String longest = "\uD83C\uDF3F".repeat(128);

        assertRefused(EMAIL, longest, ErrorCode.INVALID_CREDENTIALS, null);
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
