package io.github.samitovaekaterina.ilp.reference;

import io.github.samitovaekaterina.ilp.reference.model.PolicyVersion;
import java.time.LocalDate;
import org.springframework.test.util.ReflectionTestUtils;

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

    public static PolicyVersion policyVersion(long id, String versionNumber) {
        PolicyVersion version = policyVersion(versionNumber, LocalDate.of(2026, 11, 16), "The text of the policy.");
        ReflectionTestUtils.setField(version, "id", id);
        return version;
    }
}
