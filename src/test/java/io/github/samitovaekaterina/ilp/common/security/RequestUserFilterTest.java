package io.github.samitovaekaterina.ilp.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.FilterChain;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

class RequestUserFilterTest {

    private static final SignedInUser ANNA = new SignedInUser(42L, "anna@example.com", Set.of(Role.LEARNER));

    private static final SignedInUser BORIS = new SignedInUser(43L, "boris@example.com", Set.of(Role.TEACHER));

    private static final FilterChain NOTHING_HAPPENS = (request, response) -> {};

    private final RequestUserFilter filter = new RequestUserFilter();

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    @AfterEach
    void forgetTheSignedInUser() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void aRequestOfASignedInUserCarriesTheNumberOfThatUser() throws Exception {
        remember(signedIn(ANNA));

        filter.doFilter(request, new MockHttpServletResponse(), NOTHING_HAPPENS);

        assertThat(noted()).isEqualTo(42L);
    }

    @Test
    void aRequestThatSignsSomeoneInCarriesTheNumberOfWhoIsNowSignedIn() throws Exception {
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> remember(signedIn(ANNA)));

        assertThat(noted()).isEqualTo(42L);
    }

    @Test
    void aSignOutStillCarriesTheNumberOfWhoCameWithTheRequest() throws Exception {
        remember(signedIn(ANNA));

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> SecurityContextHolder.clearContext());

        assertThat(noted()).isEqualTo(42L);
    }

    @Test
    void whoCameWithTheRequestIsNotedEvenWhenTheRequestSignsAnotherAccountIn() throws Exception {
        remember(signedIn(ANNA));

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> remember(signedIn(BORIS)));

        assertThat(noted()).isEqualTo(42L);
    }

    @Test
    void aRequestOfAVisitorCarriesNoNumber() throws Exception {
        filter.doFilter(request, new MockHttpServletResponse(), NOTHING_HAPPENS);
        assertThat(noted()).isNull();

        // What Spring Security puts in place of a user for a visitor who is not signed in.
        remember(new AnonymousAuthenticationToken(
                "key", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
        filter.doFilter(request, new MockHttpServletResponse(), NOTHING_HAPPENS);
        assertThat(noted()).isNull();
    }

    @Test
    void theRequestGoesOnToTheRestOfTheChain() throws Exception {
        boolean[] reached = {false};

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> reached[0] = true);

        assertThat(reached[0]).isTrue();
    }

    private Object noted() {
        return request.getAttribute(SignedInUser.REQUEST_ATTRIBUTE);
    }

    private static Authentication signedIn(SignedInUser user) {
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }

    private static void remember(Authentication authentication) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
    }
}
