package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.push.PushMeterRegistry;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** The metrics go to an outside service, so their labels must not tell anything about a user. */
// As on a computer that has the variables of the real server; the address leads nowhere.
@TestPropertySource(properties = {"ILP_METRICS_ENABLED=true", "ILP_METRICS_URL=http://localhost:9/v1/metrics"})
class MetricLabelsIT extends IntegrationTestBase {

    private static final String DOMAIN = "metric-labels.test";

    // A number that no list of the application has: it can get into a label only from the address of the request.
    private static final String NUMBER = "987654321";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MeterRegistry metrics;

    @Autowired
    private List<MeterRegistry> registries;

    private TestUsers users;

    @BeforeEach
    void aUserRegistersAndAsksForAGroupAndForAnAddressThatIsNotThere() throws Exception {
        users = new TestUsers(mockMvc, DOMAIN);
        Cookie teacher = users.teacher("anna");
        mockMvc.perform(get("/api/v1/users/me").cookie(teacher)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/groups/" + NUMBER).cookie(teacher)).andExpect(status().isNotFound());
        mockMvc.perform(get("/no-such-address/" + NUMBER).cookie(teacher)).andExpect(status().isNotFound());
        mockMvc.perform(get("/no-such-address/" + NUMBER)).andExpect(status().isUnauthorized());
    }

    @AfterEach
    void removeTheUser() {
        users.removeAll();
    }

    @Test
    void theTestsSendNoMetricsEvenWithTheVariablesOfTheServer() {
        assertThat(registries).isNotEmpty().noneMatch(PushMeterRegistry.class::isInstance);
    }

    @Test
    void theRequestsAreCountedByThePatternOfTheAddress() {
        assertThat(metrics.find("http.server.requests").timers())
                .extracting(timer -> timer.getId().getTag("uri"))
                .contains("/api/v1/users/me", "/api/v1/groups/{id}");
    }

    @Test
    void theValuesOfTheDashboardAndOfTheAlertsAreMeasured() {
        assertThat(metrics.find("http.server.requests")
                        .tagKeys("method", "uri", "status", "outcome")
                        .timers())
                .isNotEmpty();
        assertThat(metrics.find("jvm.memory.used").tagKeys("area").gauges()).isNotEmpty();
        assertThat(metrics.find("jvm.memory.max").tag("area", "heap").gauges()).isNotEmpty();
        assertThat(List.of("active", "idle", "pending", "max"))
                .allSatisfy(kind -> assertThat(
                                metrics.find("hikaricp.connections." + kind).gauges())
                        .isNotEmpty());
    }

    @Test
    void noLabelTellsAnythingAboutAUser() {
        List<String> labels = metrics.getMeters().stream()
                .map(Meter::getId)
                .flatMap(id -> id.getTags().stream())
                .map(Tag::getValue)
                .distinct()
                .toList();

        assertThat(labels)
                .isNotEmpty()
                .noneMatch(label -> label.contains(DOMAIN))
                .noneMatch(label -> label.contains("anna"))
                .noneMatch(label -> label.contains(NUMBER))
                .noneMatch(label -> label.contains(TestUsers.PASSWORD));
    }
}
