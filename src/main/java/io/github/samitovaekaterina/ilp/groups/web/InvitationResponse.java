package io.github.samitovaekaterina.ilp.groups.web;

import io.github.samitovaekaterina.ilp.groups.service.CurrentInvitation;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** The code learners join a group by and the moment it stops working. */
public record InvitationResponse(
        @Schema(description = "Eight characters, without the hyphen the screen shows in the middle.")
        String code,

        @Schema(description = "The moment the code stops working, in UTC.")
        Instant validUntil) {

    static InvitationResponse from(CurrentInvitation invitation) {
        return new InvitationResponse(invitation.code(), invitation.validUntil());
    }
}
