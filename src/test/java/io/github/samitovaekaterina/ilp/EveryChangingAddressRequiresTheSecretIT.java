package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

class EveryChangingAddressRequiresTheSecretIT extends IntegrationTestBase {

    private static final List<HttpMethod> CHANGING =
            List.of(HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE);

    private static final String REFUSED_WITHOUT_THE_SECRET = "403 auth.csrf";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

    // The paths come from Spring MVC itself, so an address of any later branch gets into this test by itself.
    @Test
    void everyChangingRequestWithoutTheAntiForgerySecretIsRefusedByTheNameOfThatRefusal() throws Exception {
        List<String> paths = MappedPaths.of(context);
        // The list must really be the list of the application, or the check below would check nothing.
        assertThat(paths).contains("/api/v1/users", "/api/v1/sessions", "/api/v1/sessions/current", "/error");

        List<String> notRefused = new ArrayList<>();
        for (String path : paths) {
            for (HttpMethod method : CHANGING) {
                String answer = answerWithoutTheSecret(method, path);
                if (!answer.equals(REFUSED_WITHOUT_THE_SECRET)) {
                    notRefused.add(method + " " + path + " -> " + answer);
                }
            }
        }

        assertThat(notRefused).isEmpty();
    }

    @Test
    void aRequestThatOnlyReadsNeedsNoSecret() throws Exception {
        assertThat(mockMvc.perform(request(HttpMethod.GET, "/api/v1/languages"))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(200);
    }

    private String answerWithoutTheSecret(HttpMethod method, String path) throws Exception {
        MockHttpServletResponse answer =
                mockMvc.perform(request(method, path)).andReturn().getResponse();
        String body = answer.getContentAsString();
        String name = body.isBlank() ? "" : JSON.readTree(body).path("code").asText();
        return answer.getStatus() + " " + name;
    }
}
