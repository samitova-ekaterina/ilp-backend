package io.github.samitovaekaterina.ilp.reference;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.reference.model.PolicyVersion;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

public final class TestPolicyVersions {

    private TestPolicyVersions() {}

    // The class of the table has no setters on purpose, so a fast test fills its fields directly.
    public static PolicyVersion policyVersion(String versionNumber, LocalDate effectiveFrom, String policyText) {
        PolicyVersion version = new PolicyVersion() {};
        ReflectionTestUtils.setField(version, "versionNumber", versionNumber);
        ReflectionTestUtils.setField(version, "effectiveFrom", effectiveFrom);
        ReflectionTestUtils.setField(version, "policyText", policyText);
        return version;
    }

    /**
     * The number of the version in force, read as the screen reads it before registration: for a test with the
     * database, so that the test goes on when a new version comes into force.
     */
    public static String inForce(MockMvc mockMvc) throws Exception {
        String answer = mockMvc.perform(get("/api/v1/policy-versions/current"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return new ObjectMapper().readTree(answer).path("versionNumber").asText();
    }

    public static PolicyVersion policyVersion(long id, String versionNumber) {
        PolicyVersion version = policyVersion(versionNumber, LocalDate.of(2026, 11, 16), "The text of the policy.");
        ReflectionTestUtils.setField(version, "id", id);
        return version;
    }
}
