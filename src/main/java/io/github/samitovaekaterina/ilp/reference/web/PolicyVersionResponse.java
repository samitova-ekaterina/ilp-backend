package io.github.samitovaekaterina.ilp.reference.web;

import io.github.samitovaekaterina.ilp.reference.model.PolicyVersion;
import java.time.LocalDate;

/** The version of the policy in force: its number, its first day and its text. */
public record PolicyVersionResponse(String versionNumber, LocalDate effectiveFrom, String policyText) {

    static PolicyVersionResponse from(PolicyVersion version) {
        return new PolicyVersionResponse(
                version.getVersionNumber(), version.getEffectiveFrom(), version.getPolicyText());
    }
}
