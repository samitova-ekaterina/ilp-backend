package io.github.samitovaekaterina.ilp.groups.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** The form of joining a group as the screen sends it. */
public record MembershipRequest(
        @Schema(description = "Eight characters; spaces and hyphens are left out, and small letters count as capitals.")
        String code,

        @Schema(
                description = "The name the teacher and the group see: needed while the account has no name; not "
                        + "empty and not longer than 100 characters.")
        String displayName) {

    // Without the values: this text may reach the log, and the code lets anyone into the group.
    @Override
    public String toString() {
        return "MembershipRequest[...]";
    }
}
