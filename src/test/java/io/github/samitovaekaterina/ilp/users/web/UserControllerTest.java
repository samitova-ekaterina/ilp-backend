package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import java.net.URI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

class UserControllerTest {

    private final TestRegistration registration = new TestRegistration();

    private final UserController controller = new UserController(
            registration.service(), new SessionSignIn(CookieCsrfTokenRepository.withHttpOnlyFalse()));

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void forgetTheSignedInUser() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void aRegisteredPersonGetsTheAddressOfMeAndIsAlreadySignedIn() {
        ResponseEntity<Void> answer = controller.register(form("a quiet walk before breakfast"), request, response);

        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(answer.getHeaders().getLocation()).isEqualTo(URI.create("/api/v1/users/me"));
        assertThat(answer.hasBody()).isFalse();
        SecurityContext remembered = (SecurityContext) request.getSession(false)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(remembered.getAuthentication().getName())
                .isEqualTo(String.valueOf(TestRegistration.ID_OF_THE_NEW_USER));
    }

    @Test
    void aRefusedRegistrationSignsNobodyIn() {
        assertThatThrownBy(() -> controller.register(form("short"), request, response))
                .isInstanceOf(InvalidInputException.class);

        assertThat(request.getSession(false)).isNull();
    }

    @Test
    void theTextOfTheFormForTheLogHasNeitherThePasswordNorTheEmail() {
        assertThat(form("a quiet walk before breakfast").toString())
                .doesNotContain("quiet walk")
                .doesNotContain("anna");
    }

    private static RegistrationRequest form(String password) {
        return new RegistrationRequest(
                "anna.learner@example.com",
                password,
                "LT",
                "adult",
                null,
                null,
                "learner",
                "1.0",
                false,
                "ru",
                "Europe/Vilnius");
    }
}
