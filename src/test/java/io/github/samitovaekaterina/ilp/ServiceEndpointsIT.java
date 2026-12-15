package io.github.samitovaekaterina.ilp;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

class ServiceEndpointsIT extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void healthIsOpenAndShowsNoDetails() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void readinessIsOpenAndUp() throws Exception {
        // The pipeline waits for this answer after a deployment on Render.
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void infoShowsTheBuildVersionAndCommit() throws Exception {
        // The pipeline gives the commit in GITHUB_SHA; a build on a computer says local.
        String commit = System.getenv().getOrDefault("GITHUB_SHA", "local");
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.build.version").exists())
                .andExpect(jsonPath("$.build.commit").value(commit));
    }

    @Test
    void thePageOfTheApiDescriptionIsOpen() throws Exception {
        // The address sends the browser on to the page itself, so the page is opened too.
        String page = mockMvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is3xxRedirection())
                .andReturn()
                .getResponse()
                .getRedirectedUrl();

        mockMvc.perform(get(page))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("swagger-ui")));
    }

    @Test
    void theHealthAnswerDoesNotTellWhetherTheVisitorIsSignedIn() throws Exception {
        mockMvc.perform(get("/actuator/health").with(user("1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void metricsRefuseAVisitorWithoutTheLocalProfile() throws Exception {
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
    }

    @Test
    void metricsDoNotExistEvenForASignedInUserWithoutTheLocalProfile() throws Exception {
        mockMvc.perform(get("/actuator/metrics").with(user("1"))).andExpect(status().isNotFound());
    }

    @Test
    void otherServiceAddressesRefuseAVisitor() throws Exception {
        mockMvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
    }

    @Test
    void otherServiceAddressesDoNotExistEvenForASignedInUser() throws Exception {
        mockMvc.perform(get("/actuator/env").with(user("1"))).andExpect(status().isNotFound());
    }

    @Test
    void theListOfServiceAddressesDoesNotExistEvenForASignedInUser() throws Exception {
        mockMvc.perform(get("/actuator").with(user("1"))).andExpect(status().isNotFound());
    }

    @Nested
    @ActiveProfiles("local")
    class WithTheLocalProfile {

        @Test
        void metricsAreOpen() throws Exception {
            mockMvc.perform(get("/actuator/metrics")).andExpect(status().isOk());
        }
    }
}
