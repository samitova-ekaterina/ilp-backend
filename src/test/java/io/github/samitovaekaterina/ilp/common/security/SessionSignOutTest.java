package io.github.samitovaekaterina.ilp.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.HttpSession;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

class SessionSignOutTest {

    private final SignedInUser user = new SignedInUser(42L, "anna@example.com", Set.of(Role.LEARNER));

    private final CookieCsrfTokenRepository tokens = CookieCsrfTokenRepository.withHttpOnlyFalse();

    private final SessionSignOut signOut = new SessionSignOut(tokens);

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private Authentication signedIn;

    @BeforeEach
    void theUserIsSignedIn() {
        new SessionSignIn(tokens).signIn(new SessionStart(user, "a-mark"), request, new MockHttpServletResponse());
        signedIn = SecurityContextHolder.getContext().getAuthentication();
    }

    @AfterEach
    void forgetTheSignedInUser() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void theSessionIsClosedOnTheServer() {
        HttpSession session = request.getSession(false);

        signOut.signOut(request, response, signedIn);

        assertThat(((MockHttpSession) session).isInvalid()).isTrue();
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    void theRestOfTheSameRequestDoesNotKnowTheUserAnyMore() {
        signOut.signOut(request, response, signedIn);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void theAntiForgeryTokenOfTheSignedInUserIsDropped() {
        signOut.signOut(request, response, signedIn);

        assertThat(response.getHeaders("Set-Cookie"))
                .anySatisfy(
                        cookie -> assertThat(cookie).startsWith("XSRF-TOKEN=;").contains("Max-Age=0"));
    }
}
