package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.servlet.MockMvc;

class LearnerAddressesIT extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

    private TestUsers users;

    @BeforeEach
    void prepareTheUsers() {
        users = new TestUsers(mockMvc, "learner-addresses.test");
    }

    @AfterEach
    void removeTheTeacher() {
        users.removeAll();
    }

    @Test
    void everyAddressOfTheAttemptsRefusesAVisitorAndAUserWhoDoesNotLearn() throws Exception {
        List<String> ofAttempts = MappedPaths.of(context).stream()
                .filter(path -> path.startsWith("/api/v1/attempts"))
                .toList();
        // Without them the check below would check nothing.
        assertThat(ofAttempts).contains("/api/v1/attempts", "/api/v1/attempts/current");

        assertThat(new AddressesOfARole(mockMvc, users.onlyTeacher("dora")).notRefused(ofAttempts))
                .isEmpty();
    }
}
