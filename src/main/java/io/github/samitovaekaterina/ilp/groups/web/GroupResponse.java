package io.github.samitovaekaterina.ilp.groups.web;

import io.github.samitovaekaterina.ilp.groups.service.OwnGroup;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** What a teacher sees about one own group. */
// The short value, not the number of the row: numbers of rows would tell how many groups there are.
public record GroupResponse(
        @Schema(description = "The short value that stands for the group in addresses.")
        String id,

        String name,

        @Schema(description = "The code of a language from the list of languages.")
        String studyLanguage,

        @Schema(description = "The moment of creation, in UTC.")
        Instant createdAt,

        @Schema(
                types = {"object", "null"},
                description = "The invitation that is not revoked, also one whose time has passed, or null when it is "
                        + "revoked.")
        InvitationResponse invitation,

        @Schema(description = "The learners in the group now, by the time they joined.")
        List<MemberResponse> members) {

    static GroupResponse from(OwnGroup group) {
        return new GroupResponse(
                group.id(),
                group.name(),
                group.studyLanguage(),
                group.createdAt(),
                group.invitation() == null ? null : InvitationResponse.from(group.invitation()),
                group.members().stream().map(MemberResponse::from).toList());
    }
}
