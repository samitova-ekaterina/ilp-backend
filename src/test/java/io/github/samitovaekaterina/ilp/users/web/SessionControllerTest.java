package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.SessionMarks;
import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SessionSignOut;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.TestSignIn;
import io.github.samitovaekaterina.ilp.users.service.SessionAccounts;
import java.net.URI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

class SessionControllerTest {

    private static final String EMAIL = "anna.learner@example.com";

    private final TestSignIn signIn = new TestSignIn();

    private final CookieCsrfTokenRepository tokens = CookieCsrfTokenRepository.withHttpOnlyFalse();

    private final SessionController controller =
            new SessionController(signIn.service(), new SessionSignIn(tokens), new SessionSignOut(tokens));

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void anAccountExists() {
        signIn.registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
    }

    @AfterEach
    void forgetTheSignedInUser() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void aSignedInPersonGetsTheAddressOfTheSessionAndIsRememberedInIt() {
        ResponseEntity<Void> answer =
                controller.signIn(new SignInRequest(EMAIL, TestRegistration.PASSWORD_OF_THE_OWNER), request, response);

        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(answer.getHeaders().getLocation()).isEqualTo(URI.create("/api/v1/sessions/current"));
        assertThat(answer.hasBody()).isFalse();
        SecurityContext remembered = (SecurityContext) request.getSession(false)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(remembered.getAuthentication().getName())
                .isEqualTo(String.valueOf(TestRegistration.ID_OF_THE_OWNER));
    }

    @Test
    void theSessionOfASignedInPersonKeepsTheMarkOfThePasswordOfTheAccount() {
        controller.signIn(new SignInRequest(EMAIL, TestRegistration.PASSWORD_OF_THE_OWNER), request, response);

        assertThat(SessionMarks.keptBy(request.getSession(false)))
                .isEqualTo(new SessionAccounts(signIn.registration.accounts())
                        .current(TestRegistration.ID_OF_THE_OWNER)
                        .orElseThrow()
                        .signInMark());
    }

    @Test
    void aRefusedSignInSignsNobodyIn() {
        assertThatThrownBy(() -> controller.signIn(
                        new SignInRequest(EMAIL, "another password of enough length"), request, response))
                .isInstanceOf(RefusalException.class);

        assertThat(request.getSession(false)).isNull();
    }

    @Test
    void aSignOutClosesTheSessionOfTheRequest() {
        controller.signIn(new SignInRequest(EMAIL, TestRegistration.PASSWORD_OF_THE_OWNER), request, response);

        controller.signOut(request, response, SecurityContextHolder.getContext().getAuthentication());

        assertThat(request.getSession(false)).isNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void theTextOfTheFormForTheLogHasNeitherThePasswordNorTheEmail() {
        assertThat(new SignInRequest(EMAIL, TestRegistration.PASSWORD_OF_THE_OWNER).toString())
                .isNotBlank()
                .doesNotContain("password of the owner")
                .doesNotContain("anna");
    }
}
