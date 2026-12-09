package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.TestRegistration.MarkingEncoder;
import io.github.samitovaekaterina.ilp.users.TestSignIn;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

// The owner of the account has the number 7 here.
class SignInLogTest {

    private static final String EMAIL = "anna.learner@example.com";

    private static final String PASSWORD = TestRegistration.PASSWORD_OF_THE_OWNER;

    private static final String WRONG_PASSWORD = "another password of enough length";

    private final TestSignIn signIn = new TestSignIn();

    private final SignInService service = signIn.service();

    private final CapturedLog log = CapturedLog.of(SignInService.class);

    private AppUser owner;

    @BeforeEach
    void anAccountExists() {
        owner = signIn.registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
    }

    @AfterEach
    void stopCapturing() {
        log.close();
    }

    @Test
    void aSignInIsWrittenAsAnEventWithTheNumberOfTheUser() {
        service.signIn(EMAIL, PASSWORD);

        assertThat(log.lines()).containsExactly("INFO sign-in: user 7");
    }

    @Test
    void aWrongPasswordIsWrittenAsARefusalWithTheNumberOfTheAccountThatWasTried() {
        refused(EMAIL, WRONG_PASSWORD);

        assertThat(log.lines()).containsExactly("WARN sign-in refused: auth.invalid-credentials, user 7");
    }

    @Test
    void anAddressWithoutAnAccountIsWrittenAsARefusalWithoutANumber() {
        refused("nobody@example.com", PASSWORD);

        assertThat(log.lines()).containsExactly("WARN sign-in refused: auth.invalid-credentials");
    }

    @Test
    void anAttemptDuringAPauseIsWrittenAsARefusalOfItsOwnKind() {
        refused(EMAIL, WRONG_PASSWORD);
        refused(EMAIL, WRONG_PASSWORD);
        refused(EMAIL, WRONG_PASSWORD);

        refused(EMAIL, PASSWORD);

        assertThat(log.lines()).hasSize(4);
        assertThat(log.lines().get(3)).isEqualTo("WARN sign-in refused: auth.too-many-attempts");
    }

    @Test
    void aSignInThatMeetsAPasswordReplacedWhileItsHashWasMadeStrongerIsWrittenAsARefusal() {
        ReflectionTestUtils.setField(owner, "passwordHash", MarkingEncoder.OLD + PASSWORD);
        signIn.registration.encoder.duringTheCheck =
                () -> owner.changePasswordHash(MarkingEncoder.CURRENT + "a password set by a letter");

        refused(EMAIL, PASSWORD);

        assertThat(log.lines()).containsExactly("WARN sign-in refused: auth.invalid-credentials, user 7");
        assertThat(log.everything()).doesNotContain("anna").doesNotContain(PASSWORD);
    }

    @Test
    void neitherAnAddressNorAPasswordGetsIntoTheLog() {
        refused(EMAIL, WRONG_PASSWORD);
        refused("nobody@example.com", PASSWORD);
        service.signIn(EMAIL, PASSWORD);

        assertThat(log.lines()).hasSize(3);
        assertThat(log.everything())
                .doesNotContain("anna")
                .doesNotContain("nobody")
                .doesNotContain("example.com")
                .doesNotContain(PASSWORD)
                .doesNotContain(WRONG_PASSWORD);
    }

    private void refused(String email, String password) {
        assertThatThrownBy(() -> service.signIn(email, password)).isInstanceOf(RefusalException.class);
    }
}
