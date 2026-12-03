package io.github.samitovaekaterina.ilp.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

class SessionLifetimeFilterTest {

    private static final Duration LIFETIME = Duration.ofDays(30);

    @Test
    void aSessionOlderThanItsLifetimeIsEnded() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = (MockHttpSession) request.getSession();
        MockFilterChain chain = new MockFilterChain();

        filterAfter(session, Duration.ofDays(31)).doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isTrue();
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    void aSessionWithinItsLifetimeGoesOn() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = (MockHttpSession) request.getSession();
        MockFilterChain chain = new MockFilterChain();

        filterAfter(session, Duration.ofDays(29)).doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isFalse();
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    void theSessionStoreIsToldToKeepTheSessionOnlyForWhatIsLeftOfItsLifetime() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = (MockHttpSession) request.getSession();
        MockFilterChain chain = new MockFilterChain();

        filterAfter(session, Duration.ofDays(29)).doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(Duration.ofSeconds(session.getMaxInactiveInterval())).isEqualTo(Duration.ofDays(1));
    }

    @Test
    void aSessionWithItsLastSecondLeftGoesOn() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = (MockHttpSession) request.getSession();
        MockFilterChain chain = new MockFilterChain();

        filterAfter(session, LIFETIME.minusSeconds(1)).doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isFalse();
        assertThat(session.getMaxInactiveInterval()).isEqualTo(1);
    }

    @Test
    void aSessionWithLessThanASecondLeftIsEnded() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = (MockHttpSession) request.getSession();
        MockFilterChain chain = new MockFilterChain();

        filterAfter(session, LIFETIME.minusMillis(400)).doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void aRequestWithoutASessionGetsNone() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockFilterChain chain = new MockFilterChain();

        new SessionLifetimeFilter(LIFETIME, Clock.systemUTC()).doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(request.getSession(false)).isNull();
        assertThat(chain.getRequest()).isSameAs(request);
    }

    // The clock stands still at an exact time after the creation of the session, so the last second can be tested.
    private static SessionLifetimeFilter filterAfter(MockHttpSession session, Duration passed) {
        Instant now = Instant.ofEpochMilli(session.getCreationTime()).plus(passed);
        return new SessionLifetimeFilter(LIFETIME, Clock.fixed(now, ZoneOffset.UTC));
    }
}
