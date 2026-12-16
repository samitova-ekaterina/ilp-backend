package io.github.samitovaekaterina.ilp.groups.web;

import io.github.samitovaekaterina.ilp.groups.service.OwnGroupInList;
import io.swagger.v3.oas.annotations.media.Schema;

/** A group in the list of the groups of a teacher. */
public record GroupInListResponse(
        @Schema(description = "The short value that stands for the group in addresses.")
        String id,

        String name,

        @Schema(description = "The code of a language from the list of languages.")
        String studyLanguage,

        @Schema(description = "How many learners are in the group now.")
        long memberCount) {

    static GroupInListResponse from(OwnGroupInList group) {
        return new GroupInListResponse(group.id(), group.name(), group.studyLanguage(), group.memberCount());
    }
}
