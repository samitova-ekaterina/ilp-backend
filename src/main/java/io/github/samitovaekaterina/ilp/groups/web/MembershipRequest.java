package io.github.samitovaekaterina.ilp.groups.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** The form of joining a group as the screen sends it. */
public record MembershipRequest(
        @Schema(
                description = "Eight characters, read without spaces and hyphens and in capitals, and an unknown code "
                        + "is refused with the reason unknown.")
        String code,

        @Schema(
                description = "The name the teacher sees, needed while the account has no name, not blank and at most "
                        + "100 characters.")
        String displayName) {

    // Without the values: this text may reach the log, and the code lets anyone into the group.
    @Override
    public String toString() {
        return "MembershipRequest[...]";
    }
}
