package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.users.TestLinks;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.TestRegistration.MarkingEncoder;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PasswordResetControllerTest {

    private static final String EMAIL = "anna@example.com";
    private static final String NEW_PASSWORD = "a new phrase for the account";

    private final TestRegistration registration = new TestRegistration();

    private final PasswordResetController controller =
            new PasswordResetController(registration.passwordReset(new TestClock(TestRegistration.NOW)));

    private AppUser anna;

    @BeforeEach
    void anAccountWithAConfirmedAddressExists() {
        anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        anna.confirmEmail(TestRegistration.NOW);
    }

    @Test
    void theLetterIsWrittenForTheAddressOfTheForm() {
        controller.sendPasswordResetLetter(new PasswordResetLetterRequest(EMAIL));

        assertThat(registration.queuedLetters.letters()).hasSize(1);
        assertThat(registration.queuedLetters.letters().get(0).to()).isEqualTo(EMAIL);
    }

    @Test
    void theValueAndThePasswordOfTheFormSetTheNewPassword() {
        controller.sendPasswordResetLetter(new PasswordResetLetterRequest(EMAIL));
        String value = TestLinks.valueFrom(registration.queuedLetters.letters().get(0));

        controller.setNewPassword(new PasswordResetRequest(value, NEW_PASSWORD));

        assertThat(anna.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + NEW_PASSWORD);
    }

    @Test
    void aValueThatStandsInNoLetterIsRefusedAndSetsNothing() {
        assertThatThrownBy(() ->
                        controller.setNewPassword(new PasswordResetRequest("not-a-value-from-a-letter", NEW_PASSWORD)))
                .isInstanceOf(InvalidInputException.class);

        assertThat(anna.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + TestRegistration.PASSWORD_OF_THE_OWNER);
    }

    @Test
    void theFormsDoNotShowTheirValuesWhenTheyArePrinted() {
        assertThat(new PasswordResetLetterRequest(EMAIL).toString()).isEqualTo("PasswordResetLetterRequest[...]");
        assertThat(new PasswordResetRequest("the-value-from-the-letter", NEW_PASSWORD).toString())
                .isEqualTo("PasswordResetRequest[...]");
    }
}
