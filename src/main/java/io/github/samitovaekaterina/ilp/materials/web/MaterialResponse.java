package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.materials.service.OwnMaterial;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** A material in the answer to its owner. */
public record MaterialResponse(
        String id,
        String name,

        @Schema(
                types = {"string", "null"},
                description = "Null for a material without a level.")
        String level,

        String studyLanguage,

        @Schema(description = "Whom the material is for, students or self.")
        String audience,

        @Schema(description = "One of the words processing, parsed, text_not_extracted and not_parsed.")
        String status,

        @Schema(
                types = {"string", "null"},
                description = "While the status is processing, one of the words queued and parsing, otherwise null.")
        String state,

        @Schema(
                types = {"string", "null"},
                description =
                        "Null unless the status is not_parsed and the last parsing run ended timed_out or failed, "
                                + "then that word.")
        String outcome,

        int sizeBytes,
        int pageCount,
        Instant uploadedAt) {

    static MaterialResponse from(OwnMaterial material) {
        return new MaterialResponse(
                material.id(),
                material.name(),
                material.level(),
                material.studyLanguage(),
                material.audience(),
                material.status(),
                material.state(),
                material.outcome(),
                material.sizeBytes(),
                material.pageCount(),
                material.uploadedAt());
    }
}
