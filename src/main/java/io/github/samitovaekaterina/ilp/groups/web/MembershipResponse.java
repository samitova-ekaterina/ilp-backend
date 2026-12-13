package io.github.samitovaekaterina.ilp.groups.web;

import io.github.samitovaekaterina.ilp.groups.service.Membership;
import io.swagger.v3.oas.annotations.media.Schema;

/** The group a person has joined and the learning link the membership belongs to. */
public record MembershipResponse(
        @Schema(description = "The short value that stands for the group in addresses.")
        String groupId,

        String groupName,

        String teacherName,

        @Schema(description = "The short value that stands for the learning link in addresses.")
        String learningLinkId) {

    static MembershipResponse from(Membership membership) {
        return new MembershipResponse(
                membership.groupId(), membership.groupName(), membership.teacherName(), membership.learningLinkId());
    }
}
