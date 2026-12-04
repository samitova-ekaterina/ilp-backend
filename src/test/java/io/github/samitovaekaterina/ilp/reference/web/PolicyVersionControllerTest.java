package io.github.samitovaekaterina.ilp.reference.web;

import static io.github.samitovaekaterina.ilp.reference.TestPolicyVersions.policyVersion;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.reference.model.PolicyVersion;
import io.github.samitovaekaterina.ilp.reference.service.PolicyVersionService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PolicyVersionControllerTest {

    @Test
    void theCurrentVersionIsReturnedWithItsNumberDateAndTextOnly() throws Exception {
        PolicyVersion version = policyVersion("1.0", LocalDate.of(2026, 11, 16), "The text of the policy.");
        PolicyVersionService service = new PolicyVersionService(day -> Optional.of(version), Clock.systemUTC());
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new PolicyVersionController(service))
                .build();

        // How the date is written is checked with the assembled application, in PolicyVersionControllerIT.
        mockMvc.perform(get("/api/v1/policy-versions/current"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionNumber").value("1.0"))
                .andExpect(jsonPath("$.effectiveFrom").exists())
                .andExpect(jsonPath("$.policyText").value("The text of the policy."))
                .andExpect(jsonPath("$.length()").value(3));
    }
}
