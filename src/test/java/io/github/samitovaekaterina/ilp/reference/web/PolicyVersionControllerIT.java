package io.github.samitovaekaterina.ilp.reference.web;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

class PolicyVersionControllerIT extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @AfterEach
    void removeTheAddedVersions() {
        asOwner().update("DELETE FROM core.policy_version WHERE version_number IN ('1.1', '2.0')");
    }

    @Test
    void theVersionAddedByTheMigrationsIsCurrentAndIsReadWithoutSignIn() throws Exception {
        mockMvc.perform(get("/api/v1/policy-versions/current"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionNumber").value("1.0"))
                .andExpect(jsonPath("$.effectiveFrom").value("2026-11-16"))
                .andExpect(jsonPath("$.policyText").value(startsWith("ILP Personal Data Processing Policy.")))
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void theLatestVersionAlreadyInForceIsCurrentAndAFutureOneWaits() throws Exception {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        // A day of margin on both sides: the result must not depend on midnight passing while the test runs.
        addVersion("1.1", today.minusDays(1));
        addVersion("2.0", today.plusDays(2));

        mockMvc.perform(get("/api/v1/policy-versions/current"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionNumber").value("1.1"))
                .andExpect(jsonPath("$.effectiveFrom").value(today.minusDays(1).toString()));
    }

    private static void addVersion(String number, LocalDate effectiveFrom) {
        asOwner()
                .update(
                        "INSERT INTO core.policy_version (version_number, effective_from, policy_text)"
                                + " VALUES (?, CAST(? AS date), 'A text for the test.')",
                        number,
                        effectiveFrom.toString());
    }
}
