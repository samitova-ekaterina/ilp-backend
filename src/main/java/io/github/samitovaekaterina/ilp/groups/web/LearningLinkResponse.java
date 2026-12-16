package io.github.samitovaekaterina.ilp.groups.web;

import io.github.samitovaekaterina.ilp.groups.service.OwnLink;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** An open learning link as its learner sees it. */
public record LearningLinkResponse(
        @Schema(description = "The short value that stands for the learning link in addresses.")
        String id,

        @Schema(description = "with_teacher or self_directed.")
        String kind,

        @Schema(description = "The code of a language from the list of languages.")
        String studyLanguage,

        @Schema(
                types = {"string", "null"},
                description = "Null for a self_directed link.")
        String teacherName,

        @Schema(description = "The moment the link began, in UTC.")
        Instant startedAt,

        @Schema(description = "The groups the link is in now, by the time of joining.")
        List<LinkGroupResponse> groups) {

    static LearningLinkResponse from(OwnLink link) {
        return new LearningLinkResponse(
                link.id(),
                link.kind(),
                link.studyLanguage(),
                link.teacherName(),
                link.startedAt(),
                link.groups().stream().map(LinkGroupResponse::from).toList());
    }
}
