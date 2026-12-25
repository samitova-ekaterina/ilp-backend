package io.github.samitovaekaterina.ilp.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.DefaultCsrfToken;

class AntiForgeryHeaderTest {

    private static final CsrfToken TOKEN = new DefaultCsrfToken("X-XSRF-TOKEN", "_csrf", "token");

    private final AntiForgeryHeader handler = new AntiForgeryHeader();

    @Test
    void theTokenIsTakenFromItsHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-XSRF-TOKEN", "sent");

        assertThat(handler.resolveCsrfTokenValue(request, TOKEN)).isEqualTo("sent");
    }

    @Test
    void theFieldsOfTheFormAreNotEvenRead() {
        MockHttpServletRequest request = new MockHttpServletRequest() {
            @Override
            public String getParameter(String name) {
                throw new AssertionError("Reading a field makes the server take in the whole form");
            }
        };

        assertThat(handler.resolveCsrfTokenValue(request, TOKEN)).isNull();
    }

    @Test
    void theTokenIsAskedForWithEveryRequestSoTheCookieIsSent() {
        AtomicInteger asked = new AtomicInteger();
        MockHttpServletRequest request = new MockHttpServletRequest();

        handler.handle(request, new MockHttpServletResponse(), () -> {
            asked.incrementAndGet();
            return TOKEN;
        });

        assertThat(asked.get()).isPositive();
        assertThat(((CsrfToken) request.getAttribute(CsrfToken.class.getName())).getToken())
                .isEqualTo("token");
    }
}
