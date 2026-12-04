package io.github.samitovaekaterina.ilp.users.service;

import static io.github.samitovaekaterina.ilp.users.TestRegistration.validForm;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.users.TestRegistration;
import org.junit.jupiter.api.Test;

class RegistrationCommandTest {

    @Test
    void theTextForTheLogHasNeitherThePasswordNorTheEmail() {
        String text = validForm().toCommand().toString();

        assertThat(text)
                .isNotBlank()
                .doesNotContain(TestRegistration.GOOD_PASSWORD)
                .doesNotContainIgnoringCase("anna");
    }
}
