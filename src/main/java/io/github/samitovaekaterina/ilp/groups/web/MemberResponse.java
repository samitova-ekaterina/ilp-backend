package io.github.samitovaekaterina.ilp.groups.web;

import io.github.samitovaekaterina.ilp.groups.service.Member;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** A learner in a group as the teacher sees it. */
// Without the e-mail address: the teacher does not need it to teach.
public record MemberResponse(
        @Schema(description = "The short value of the learning link, which names the member in the address of removal.")
        String id,

        @Schema(
                types = {"string", "null"},
                description = "Null while the learner has no name.")
        String displayName,

        @Schema(description = "The moment of joining, in UTC.")
        Instant joinedAt) {

    static MemberResponse from(Member member) {
        return new MemberResponse(member.id(), member.displayName(), member.joinedAt());
    }
}
