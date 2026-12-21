package io.github.samitovaekaterina.ilp.reference.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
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
        asOwner().update("DELETE FROM core.policy_version WHERE version_number IN ('9.1', '9.2')");
    }

    @Test
    void theLatestVersionAddedByTheMigrationsIsCurrentAndIsReadWithoutSignIn() throws Exception {
        mockMvc.perform(get("/api/v1/policy-versions/current"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionNumber").value("1.1"))
                .andExpect(jsonPath("$.effectiveFrom").value("2026-12-21"))
                .andExpect(jsonPath("$.policyText")
                        .value(startsWith("ILP Terms of Use and Personal Data Processing Policy. Version 1.1.")))
                .andExpect(jsonPath("$.policyText").value(containsString("11. Uploaded materials.")))
                .andExpect(jsonPath("$.policyText").value(not(containsString("example.com"))))
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void theLatestVersionAlreadyInForceIsCurrentAndAFutureOneWaits() throws Exception {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        // Today, not yesterday: a version of the migrations may start today, and of two versions of one day the one
        // added later is current. Midnight passing while the test runs leaves today in force; the future one has two
        // days of margin.
        addVersion("9.1", today);
        addVersion("9.2", today.plusDays(2));

        mockMvc.perform(get("/api/v1/policy-versions/current"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionNumber").value("9.1"))
                .andExpect(jsonPath("$.effectiveFrom").value(today.toString()));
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
