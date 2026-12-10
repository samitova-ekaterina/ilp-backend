package io.github.samitovaekaterina.ilp.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

class SessionSignInTest {

    private final SignedInUser user = new SignedInUser(42L, "anna@example.com", Set.of(Role.LEARNER));

    private final SessionStart start = new SessionStart(user, "the-mark-of-the-password");

    private final SessionSignIn signIn = new SessionSignIn(CookieCsrfTokenRepository.withHttpOnlyFalse());

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void forgetTheSignedInUser() {
        // The sign-in also tells the current thread who is signed in; the next test must start without it.
        SecurityContextHolder.clearContext();
    }

    @Test
    void theSessionRemembersWhoIsSignedInUnderTheNumberOfTheUser() {
        signIn.signIn(start, request, response);

        SecurityContext remembered = (SecurityContext) request.getSession(false)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(remembered.getAuthentication().getPrincipal()).isEqualTo(user);
        assertThat(remembered.getAuthentication().getName()).isEqualTo("42");
        assertThat(remembered.getAuthentication().isAuthenticated()).isTrue();
        assertThat(remembered.getAuthentication().getAuthorities())
                .extracting(Object::toString)
                .containsExactly("ROLE_LEARNER");
    }

    @Test
    void theRestOfTheSameRequestAlreadyKnowsTheUser() {
        signIn.signIn(start, request, response);

        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal())
                .isEqualTo(user);
    }

    @Test
    void aSessionBegunBeforeTheSignInIsClosedAndANewOneBeginsWithAnotherId() {
        MockHttpSession earlier = (MockHttpSession) request.getSession(true);
        earlier.setAttribute("kept-by-the-earlier-session", "anything");

        signIn.signIn(start, request, response);

        assertThat(earlier.isInvalid()).isTrue();
        assertThat(request.getSession(false).getId()).isNotEqualTo(earlier.getId());
        assertThat(request.getSession(false).getAttribute("kept-by-the-earlier-session"))
                .isNull();
    }

    @Test
    void changedDataOfTheUserAreRememberedByTheSameSession() {
        signIn.signIn(start, request, response);
        String idOfTheSession = request.getSession(false).getId();
        SignedInUser withANewAddress = new SignedInUser(42L, "anna.new@example.com", Set.of(Role.LEARNER));

        signIn.refresh(withANewAddress, request, response);

        assertThat(request.getSession(false).getId()).isEqualTo(idOfTheSession);
        SecurityContext remembered = (SecurityContext) request.getSession(false)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        SignedInUser rememberedUser =
                (SignedInUser) remembered.getAuthentication().getPrincipal();
        assertThat(rememberedUser.email()).isEqualTo("anna.new@example.com");
        assertThat(remembered.getAuthentication().getName()).isEqualTo("42");
        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal())
                .isSameAs(withANewAddress);
    }

    @Test
    void theSessionKeepsTheMarkOfThePasswordThePersonWasLetInBy() {
        signIn.signIn(start, request, response);

        assertThat(request.getSession(false).getAttribute(SessionCheckFilter.SESSION_ATTRIBUTE))
                .isEqualTo("the-mark-of-the-password");
    }

    @Test
    void refreshingTheDataOfTheUserLeavesTheMarkOfThePasswordAsItWas() {
        signIn.signIn(start, request, response);

        signIn.refresh(new SignedInUser(42L, "anna.new@example.com", Set.of(Role.LEARNER)), request, response);

        assertThat(request.getSession(false).getAttribute(SessionCheckFilter.SESSION_ATTRIBUTE))
                .isEqualTo("the-mark-of-the-password");
    }

    @Test
    void afterAChangeOfTheSignInDataTheSameSessionGoesOnWithTheNewDataAndTheNewMark() {
        signIn.signIn(start, request, response);
        String idOfTheSession = request.getSession(false).getId();
        SignedInUser withANewAddress = new SignedInUser(42L, "anna.new@example.com", Set.of(Role.LEARNER));
        MockHttpServletResponse answerOfTheNextRequest = new MockHttpServletResponse();

        signIn.continueWith(
                new SessionStart(withANewAddress, "the-mark-of-the-new-data"), request, answerOfTheNextRequest);

        assertThat(request.getSession(false).getId()).isEqualTo(idOfTheSession);
        assertThat(request.getSession(false).getAttribute(SessionCheckFilter.SESSION_ATTRIBUTE))
                .isEqualTo("the-mark-of-the-new-data");
        SecurityContext remembered = (SecurityContext) request.getSession(false)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(remembered.getAuthentication().getPrincipal()).isEqualTo(withANewAddress);
        // The session goes on, so the anti-forgery token stays as it was.
        assertThat(answerOfTheNextRequest.getHeaders("Set-Cookie")).isEmpty();
    }

    @Test
    void theSessionOfARequestIsNamedByItsIdAndByTheMarkItKeepsNow() {
        signIn.signIn(start, request, response);
        String idOfTheSession = request.getSession(false).getId();
        assertThat(signIn.sessionOf(request)).isEqualTo(new RequestSession(idOfTheSession, "the-mark-of-the-password"));

        signIn.continueWith(new SessionStart(user, "the-mark-of-the-new-data"), request, response);

        assertThat(signIn.sessionOf(request)).isEqualTo(new RequestSession(idOfTheSession, "the-mark-of-the-new-data"));
    }

    @Test
    void refreshingTheDataDoesNotTouchTheAntiForgeryToken() {
        signIn.signIn(start, request, response);
        MockHttpServletResponse answerOfTheNextRequest = new MockHttpServletResponse();

        signIn.refresh(user, request, answerOfTheNextRequest);

        assertThat(answerOfTheNextRequest.getHeaders("Set-Cookie")).isEmpty();
    }

    @Test
    void theAntiForgeryTokenOfTheVisitorIsDropped() {
        request.setCookies(new Cookie("XSRF-TOKEN", "the-token-of-the-visitor"));

        signIn.signIn(start, request, response);

        assertThat(response.getHeaders("Set-Cookie"))
                .anySatisfy(
                        cookie -> assertThat(cookie).startsWith("XSRF-TOKEN=;").contains("Max-Age=0"));
    }

    @Test
    void aVisitorWithoutATokenGetsNoTokenCookieFromTheSignIn() {
        signIn.signIn(start, request, response);

        assertThat(response.getHeaders("Set-Cookie")).noneMatch(cookie -> cookie.startsWith("XSRF-TOKEN"));
    }
}
