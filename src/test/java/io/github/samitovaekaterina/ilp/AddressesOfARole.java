package io.github.samitovaekaterina.ilp;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Asks addresses by every method and collects the answers that are not the expected refusal. */
final class AddressesOfARole {

    // Without TRACE: Spring Security rejects it before any rule is applied.
    private static final List<HttpMethod> EVERY_METHOD = List.of(
            HttpMethod.GET,
            HttpMethod.HEAD,
            HttpMethod.POST,
            HttpMethod.PUT,
            HttpMethod.PATCH,
            HttpMethod.DELETE,
            HttpMethod.OPTIONS);

    private static final ObjectMapper JSON = new ObjectMapper();

    private final MockMvc mockMvc;

    private final Cookie withoutTheRole;

    AddressesOfARole(MockMvc mockMvc, Cookie withoutTheRole) {
        this.mockMvc = mockMvc;
        this.withoutTheRole = withoutTheRole;
    }

    /** Gives the addresses that do not refuse a visitor as one, or a user without the role by it. */
    List<String> notRefused(List<String> paths) throws Exception {
        List<String> wrong = new ArrayList<>();
        for (String path : paths) {
            for (HttpMethod method : EVERY_METHOD) {
                expect(method, path, null, "401 auth.unauthenticated", wrong);
                expect(method, path, withoutTheRole, "403 auth.forbidden", wrong);
            }
        }
        return wrong;
    }

    // The anti-forgery token is sent, so that a refusal can only be about the sign-in or the role.
    private void expect(HttpMethod method, String path, Cookie session, String expected, List<String> wrong)
            throws Exception {
        MockHttpServletRequestBuilder asked = request(method, path).with(AntiForgery.token());
        if (session != null) {
            asked.cookie(session);
        }
        MockHttpServletResponse answer = mockMvc.perform(asked).andReturn().getResponse();
        String body = answer.getContentAsString();
        // The answer to HEAD has no body: its status alone is compared.
        String name = body.isBlank()
                ? expected.substring(4)
                : JSON.readTree(body).path("code").asText();
        String got = answer.getStatus() + " " + name;
        if (!got.equals(expected)) {
            wrong.add(
                    method + " " + path + (session == null ? " without sign-in" : " without the role") + " -> " + got);
        }
    }
}
