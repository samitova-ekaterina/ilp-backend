package io.github.samitovaekaterina.ilp.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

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

    // The cookie itself, not the text of the header: the mock answer leaves SameSite out of that text.
    private static Cookie cookieOfTheToken(CookieCsrfTokenRepository repository) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        repository.saveToken(repository.generateToken(request), request, response);
        return response.getCookie("XSRF-TOKEN");
    }
}
