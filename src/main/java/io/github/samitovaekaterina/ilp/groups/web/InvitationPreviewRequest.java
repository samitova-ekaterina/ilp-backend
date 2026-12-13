package io.github.samitovaekaterina.ilp.groups.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** The code of an invitation as the screen sends it, typed by the person or taken from the link. */
public record InvitationPreviewRequest(
        @Schema(description = "Eight characters; spaces and hyphens are left out, and small letters count as capitals.")
        String code) {

    // Without the code: this text may reach the log, and the code lets anyone into the group.
    @Override
    public String toString() {
        return "InvitationPreviewRequest[...]";
    }
}
