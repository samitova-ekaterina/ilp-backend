package io.github.samitovaekaterina.ilp.users.service;

import static io.github.samitovaekaterina.ilp.users.TestRegistration.NO_FAULTS_OF_THE_FORM;
import static io.github.samitovaekaterina.ilp.users.TestRegistration.validForm;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

// A new account gets the number 100 here; the owner of a taken address has the number 7.
class RegistrationLogTest {

    private static final String TAKEN = "anna.learner@example.com";

    private final TestRegistration registration = new TestRegistration();

    private final RegistrationService service = registration.service();

    private final CapturedLog log = CapturedLog.of(RegistrationService.class);

    @AfterEach
    void stopCapturing() {
        log.close();
    }

    @Test
    void aRegistrationIsWrittenAsAnEventWithTheNumberOfTheNewUser() {
        service.register(validForm().toCommand(), NO_FAULTS_OF_THE_FORM);

        assertThat(log.lines()).containsExactly("INFO registration: user 100");
    }

    @Test
    void aRegistrationWithATakenAddressIsWrittenAsARefusalWithTheNumberOfTheOwner() {
        registration.alreadyRegistered(TAKEN, TestRegistration.ID_OF_RUSSIAN);

        refused();

        assertThat(log.lines()).containsExactly("WARN registration refused: user.email-taken, user 7");
    }

    @Test
    void anAttemptDuringAPauseIsWrittenAsARefusalOfItsOwnKind() {
        registration.alreadyRegistered(TAKEN, TestRegistration.ID_OF_RUSSIAN);
        refused();
        refused();
        refused();

        refused();

        assertThat(log.lines()).hasSize(4);
        assertThat(log.lines().get(3)).isEqualTo("WARN registration refused: auth.too-many-attempts, user 7");
    }

    @Test
    void aFormThatBreaksARuleIsNotAnEventAndNotARefusalOfTheLog() {
        TestRegistration.Form form = validForm();
        form.password = "short";

        assertThatThrownBy(() -> service.register(form.toCommand(), NO_FAULTS_OF_THE_FORM))
                .isNotInstanceOf(RefusalException.class);

        assertThat(log.lines()).isEmpty();
    }

    @Test
    void neitherAnAddressNorAPasswordGetsIntoTheLog() {
        service.register(validForm().toCommand(), NO_FAULTS_OF_THE_FORM);
        refused();

        assertThat(log.lines()).hasSize(2);
        assertThat(log.everything())
                .doesNotContainIgnoringCase("anna")
                .doesNotContain("example.com")
                .doesNotContain(TestRegistration.GOOD_PASSWORD);
    }

    private void refused() {
        assertThatThrownBy(() -> service.register(validForm().toCommand(), NO_FAULTS_OF_THE_FORM))
                .isInstanceOf(RefusalException.class);
    }
}
