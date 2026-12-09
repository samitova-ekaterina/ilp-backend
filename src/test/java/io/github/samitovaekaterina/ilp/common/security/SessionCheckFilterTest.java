package io.github.samitovaekaterina.ilp.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

class SessionCheckFilterTest {

    private static final SignedInUser ANNA = new SignedInUser(42L, "anna@example.com", Set.of(Role.LEARNER));

    private static final String MARK_OF_THE_PASSWORD_NOW = "the-mark-of-the-sign-in-data-now";

    /** The numbers of the accounts the filter has asked about. */
    private final List<Long> asked = new ArrayList<>();

    private Optional<SessionStart> accountNow = Optional.of(new SessionStart(ANNA, MARK_OF_THE_PASSWORD_NOW));

    private final SessionCheckFilter filter = new SessionCheckFilter(userId -> {
        asked.add(userId);
        return accountNow;
    });

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private final MockFilterChain chain = new MockFilterChain();

    @AfterEach
    void forgetTheSignedInUser() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void aSessionLetInByThePasswordTheAccountHasNowGoesOn() throws Exception {
        MockHttpSession session = sessionWithTheMark(MARK_OF_THE_PASSWORD_NOW);
        remember(ANNA.toAuthentication());

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isFalse();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal())
                .isEqualTo(ANNA);
        assertThat(asked).containsExactly(42L);
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    void aSessionLetInByAPasswordTheAccountNoLongerHasIsEndedAndTheRequestGoesOnAsOfAVisitor() throws Exception {
        MockHttpSession session = sessionWithTheMark("the-mark-of-an-earlier-password");
        remember(ANNA.toAuthentication());

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    void aSessionWithoutAMarkIsEnded() throws Exception {
        MockHttpSession session = (MockHttpSession) request.getSession();
        remember(ANNA.toAuthentication());

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void aSessionWhoseAccountIsGoneIsEnded() throws Exception {
        MockHttpSession session = sessionWithTheMark(MARK_OF_THE_PASSWORD_NOW);
        remember(ANNA.toAuthentication());
        accountNow = Optional.empty();

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void theEndOfSuchASessionIsWrittenToTheLogAsARefusalWithTheNumberOfTheUserAndWithoutTheMarks() throws Exception {
        sessionWithTheMark("the-mark-of-earlier-data");
        remember(ANNA.toAuthentication());

        try (CapturedLog log = CapturedLog.of(SessionCheckFilter.class)) {
            filter.doFilter(request, new MockHttpServletResponse(), chain);

            assertThat(log.lines()).containsExactly("WARN session-check refused: auth.unauthenticated, user 42");
            assertThat(log.fieldsOf(0))
                    .containsExactly(
                            "event.action=session-check",
                            "event.outcome=failure",
                            "event.reason=auth.unauthenticated",
                            "user.id=42");
            assertThat(log.everything()).doesNotContain("the-mark").doesNotContain("anna@example.com");
        }
    }

    @Test
    void aSessionThatGoesOnWritesNothingToTheLog() throws Exception {
        sessionWithTheMark(MARK_OF_THE_PASSWORD_NOW);
        remember(ANNA.toAuthentication());

        try (CapturedLog log = CapturedLog.of(SessionCheckFilter.class)) {
            filter.doFilter(request, new MockHttpServletResponse(), chain);

            assertThat(log.lines()).isEmpty();
        }
    }

    @Test
    void aSessionWhoseRolesHaveFallenBehindGetsTheRolesOfTheAccountAndGoesOn() throws Exception {
        MockHttpSession session = sessionWithTheMark(MARK_OF_THE_PASSWORD_NOW);
        remember(ANNA.toAuthentication());
        SignedInUser teachingNow = new SignedInUser(42L, "anna@example.com", Set.of(Role.LEARNER, Role.TEACHER));
        accountNow = Optional.of(new SessionStart(teachingNow, MARK_OF_THE_PASSWORD_NOW));

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isFalse();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal())
                .isEqualTo(teachingNow);
        // Kept in the session: the next request comes with the roles of the account.
        SecurityContext kept = (SecurityContext)
                session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(kept.getAuthentication().getPrincipal()).isEqualTo(teachingNow);
        assertThat(kept.getAuthentication().getAuthorities())
                .extracting(Object::toString)
                .containsExactly("ROLE_TEACHER", "ROLE_LEARNER");
    }

    @Test
    void aSessionThatAgreesWithItsAccountIsNotWrittenAgain() throws Exception {
        MockHttpSession session = sessionWithTheMark(MARK_OF_THE_PASSWORD_NOW);
        remember(ANNA.toAuthentication());

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY))
                .isNull();
    }

    @Test
    void aVisitorWithASessionIsNotAskedAboutAndKeepsTheSession() throws Exception {
        MockHttpSession session = (MockHttpSession) request.getSession();
        remember(new AnonymousAuthenticationToken(
                "key", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isFalse();
        assertThat(asked).isEmpty();
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    void aSessionInWhichNobodyIsKnownAtAllIsLeftAlone() throws Exception {
        MockHttpSession session = (MockHttpSession) request.getSession();

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isFalse();
        assertThat(asked).isEmpty();
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    void aRequestWithoutASessionGetsNoneAndNoAccountIsAskedAbout() throws Exception {
        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(request.getSession(false)).isNull();
        assertThat(asked).isEmpty();
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    void aUserMadeKnownWithoutASessionIsNotAskedAbout() throws Exception {
        remember(ANNA.toAuthentication());

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(asked).isEmpty();
        assertThat(request.getSession(false)).isNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal())
                .isEqualTo(ANNA);
    }

    @Test
    void aSessionOfSomethingOtherThanAUserOfTheApplicationIsLeftAlone() throws Exception {
        MockHttpSession session = (MockHttpSession) request.getSession();
        remember(UsernamePasswordAuthenticationToken.authenticated("a-name", null, List.of()));

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isFalse();
        assertThat(asked).isEmpty();
    }

    private MockHttpSession sessionWithTheMark(String mark) {
        MockHttpSession session = (MockHttpSession) request.getSession();
        session.setAttribute(SessionCheckFilter.SESSION_ATTRIBUTE, mark);
        return session;
    }

    private static void remember(Authentication authentication) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
    }
}
