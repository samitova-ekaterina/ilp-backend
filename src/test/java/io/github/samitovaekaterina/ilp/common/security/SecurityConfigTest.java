package io.github.samitovaekaterina.ilp.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.DefaultSecurityFilterChain;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;

// The method of the configuration is called directly: a context of Spring is made once and would not call it again.
class SecurityConfigTest {

    @Test
    void theCookieOfTheTokenIsStrictAndSecureWhereTheCookieOfTheSessionIsSecure() {
        Cookie cookie = cookieOfTheToken(new SecurityConfig().csrfTokenRepository(true));

        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Strict");
        assertThat(cookie.getSecure()).isTrue();
        // The front end reads this cookie, unlike the cookie of the session.
        assertThat(cookie.isHttpOnly()).isFalse();
    }

    @Test
    void whereTheCookieOfTheSessionIsNotSecureNeitherIsTheCookieOfTheToken() {
        Cookie cookie = cookieOfTheToken(new SecurityConfig().csrfTokenRepository(false));

        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Strict");
        assertThat(cookie.getSecure()).isFalse();
    }

    @Test
    void theChainMadeByTheBuilderComesBackWithTheFiltersOfTheApplicationInTheirPlaces() throws Exception {
        // Only a context of Spring assembles the real builder; this stand-in answers every call with itself.
        HttpSecurity http = mock(HttpSecurity.class, RETURNS_SELF);
        DefaultSecurityFilterChain chain = new DefaultSecurityFilterChain(AnyRequestMatcher.INSTANCE);
        doReturn(chain).when(http).build();

        SecurityFilterChain made = new SecurityConfig()
                .securityFilterChain(
                        http,
                        new RefusalHandler((request, response, handler, failure) -> null),
                        new SessionSettings(Duration.ofDays(30)),
                        Clock.systemUTC(),
                        userId -> Optional.empty(),
                        new MockEnvironment(),
                        new SecurityConfig().csrfTokenRepository(true));

        assertThat(made).isSameAs(chain);
        verify(http).addFilterBefore(any(SessionLifetimeFilter.class), eq(SecurityContextHolderFilter.class));
        verify(http).addFilterAfter(any(SessionCheckFilter.class), eq(SecurityContextHolderFilter.class));
        verify(http).addFilterAfter(any(RequestUserFilter.class), eq(SessionCheckFilter.class));
    }

    // The cookie itself, not the text of the header: the mock answer leaves SameSite out of that text.
    private static Cookie cookieOfTheToken(CookieCsrfTokenRepository repository) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        repository.saveToken(repository.generateToken(request), request, response);
        return response.getCookie("XSRF-TOKEN");
    }
}
