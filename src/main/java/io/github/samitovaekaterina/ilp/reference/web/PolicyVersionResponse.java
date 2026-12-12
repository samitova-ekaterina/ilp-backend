package io.github.samitovaekaterina.ilp.reference.web;

import io.github.samitovaekaterina.ilp.reference.model.PolicyVersion;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

/** The version of the policy in force: its number, its first day and its text. */
public record PolicyVersionResponse(
        @Schema(description = "Sent at registration as acceptedPolicyVersion.")
        String versionNumber,

        @Schema(description = "The first day in force, by UTC.")
        LocalDate effectiveFrom,

        String policyText) {

    static PolicyVersionResponse from(PolicyVersion version) {
        return new PolicyVersionResponse(
                version.getVersionNumber(), version.getEffectiveFrom(), version.getPolicyText());
    }
}
