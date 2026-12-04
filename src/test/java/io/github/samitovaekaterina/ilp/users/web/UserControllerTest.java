package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import java.net.URI;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

class UserControllerTest {

    private final TestRegistration registration = new TestRegistration();

    private final UserController controller = new UserController(
            registration.service(),
            registration.profiles(),
            new SessionSignIn(CookieCsrfTokenRepository.withHttpOnlyFalse()));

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
                .isNotBlank()
                .doesNotContain("quiet walk")
                .doesNotContain("anna");
    }

    @Test
    void whoAmITellsTheDataOfTheAccountAndTheRolesKeptInTheSession() {
        registration.alreadyRegistered("anna.learner@example.com", TestRegistration.ID_OF_RUSSIAN);
        SignedInUser signedIn = new SignedInUser(
                TestRegistration.ID_OF_THE_OWNER, "anna.learner@example.com", Set.of(Role.LEARNER, Role.TEACHER));

        MeResponse me = controller.findMe(
                UsernamePasswordAuthenticationToken.authenticated(signedIn, null, signedIn.authorities()));

        // The roles go in the order of their list, whatever the order in the session.
        assertThat(me)
                .isEqualTo(new MeResponse(
                        "anna.learner@example.com",
                        null,
                        List.of("teacher", "learner"),
                        "ru",
                        "Europe/Vilnius",
                        false,
                        false));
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
