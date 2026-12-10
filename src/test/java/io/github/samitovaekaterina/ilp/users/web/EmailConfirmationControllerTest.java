package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.users.TestLinks;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

class EmailConfirmationControllerTest {

    private static final String EMAIL = "anna@example.com";

    private final TestRegistration registration = new TestRegistration();
    private final EmailConfirmationController controller =
            new EmailConfirmationController(registration.emailConfirmation(new TestClock(TestRegistration.NOW)));
    private final AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    @Test
    void theLetterIsSentAgainToThePersonOfTheSession() {
        controller.sendConfirmationLetterAgain(signedIn(TestRegistration.ID_OF_THE_OWNER));

        assertThat(registration.queuedLetters.letters()).hasSize(1);
        assertThat(registration.queuedLetters.letters().get(0).to()).isEqualTo(EMAIL);
    }

    @Test
    void theValueOfTheFormConfirmsTheAddress() {
        controller.sendConfirmationLetterAgain(signedIn(TestRegistration.ID_OF_THE_OWNER));
        String value = TestLinks.valueFrom(registration.queuedLetters.letters().get(0));

        controller.confirmEmail(new EmailConfirmationRequest(value));

        assertThat(anna.isEmailConfirmed()).isTrue();
    }

    @Test
    void aValueThatStandsInNoLinkIsRefusedAndConfirmsNothing() {
        assertThatThrownBy(() -> controller.confirmEmail(new EmailConfirmationRequest("not-a-value-from-a-letter")))
                .isInstanceOf(InvalidInputException.class);

        assertThat(anna.isEmailConfirmed()).isFalse();
    }

    @Test
    void theFormDoesNotShowItsValueWhenItIsPrinted() {
        assertThat(new EmailConfirmationRequest("the-value-from-the-letter").toString())
                .isEqualTo("EmailConfirmationRequest[...]");
    }

    private static Authentication signedIn(long userId) {
        SignedInUser user = new SignedInUser(userId, EMAIL, Set.of(Role.LEARNER));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
