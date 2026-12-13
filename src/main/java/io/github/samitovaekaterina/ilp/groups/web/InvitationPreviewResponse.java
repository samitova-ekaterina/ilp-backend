package io.github.samitovaekaterina.ilp.groups.web;

import io.github.samitovaekaterina.ilp.groups.service.InvitationPreview;
import io.swagger.v3.oas.annotations.media.Schema;

/** What a person sees of a group before joining it. */
public record InvitationPreviewResponse(
        String groupName,

        String teacherName,

        @Schema(description = "The code of a language from the list of languages.")
        String studyLanguage) {

    static InvitationPreviewResponse from(InvitationPreview preview) {
        return new InvitationPreviewResponse(preview.groupName(), preview.teacherName(), preview.studyLanguage());
    }
}
