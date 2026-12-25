package io.github.samitovaekaterina.ilp.materials.web;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.web.multipart.MultipartFile;

/** The form of an upload as the screen sends it. */
// No checks of the form here: the service checks every rule and names every fault in one answer.
public record MaterialUploadRequest(
        @Schema(
                description = "A PDF within the limits of an upload, and its name becomes the name of the material.",
                requiredMode = Schema.RequiredMode.REQUIRED)
        MultipartFile file,

        @Schema(
                description = "The name of a level from the list of levels.",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String level,

        @Schema(
                description = "The code of a language from the list of languages of materials.",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String studyLanguage,

        @Schema(description = "Whom the material is for, students or self, and self when the field is not sent.")
        String audience,

        @Schema(
                description = "Must be true, the user confirms the right to upload the file.",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String rightsConfirmed) {

    // Without the file: its name may say who the user is, and this text may reach the log.
    @Override
    public String toString() {
        return "MaterialUploadRequest[...]";
    }
}
