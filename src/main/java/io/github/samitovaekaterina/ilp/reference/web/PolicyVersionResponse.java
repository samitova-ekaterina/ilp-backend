package io.github.samitovaekaterina.ilp.reference.web;

import io.github.samitovaekaterina.ilp.reference.model.PolicyVersion;
import java.time.LocalDate;

public record PolicyVersionResponse(String versionNumber, LocalDate effectiveFrom, String policyText) {

    static PolicyVersionResponse from(PolicyVersion version) {
        return new PolicyVersionResponse(
                version.getVersionNumber(), version.getEffectiveFrom(), version.getPolicyText());
    }
}
