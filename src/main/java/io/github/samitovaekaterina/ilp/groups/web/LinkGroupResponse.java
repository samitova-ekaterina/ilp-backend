package io.github.samitovaekaterina.ilp.groups.web;

import io.github.samitovaekaterina.ilp.groups.service.LinkGroup;
import io.swagger.v3.oas.annotations.media.Schema;

/** A group a learning link is in now. */
public record LinkGroupResponse(
        @Schema(description = "The short value that stands for the group in addresses.")
        String id,

        String name) {

    static LinkGroupResponse from(LinkGroup group) {
        return new LinkGroupResponse(group.id(), group.name());
    }
}
