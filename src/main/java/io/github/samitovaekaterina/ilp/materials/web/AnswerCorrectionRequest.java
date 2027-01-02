package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.materials.service.PartCorrection;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** The corrected parts of a task. */
// The rules are checked by the service, which names every fault with the place of its part.
public record AnswerCorrectionRequest(
        @ArraySchema(
                minItems = 1,
                arraySchema =
                        @Schema(
                                description =
                                        "The parts to change, at least one, while the other parts stay as they are.",
                                requiredMode = Schema.RequiredMode.REQUIRED))
        List<Part> parts) {

    List<PartCorrection> corrections() {
        return parts == null ? List.of() : parts.stream().map(Part::correction).toList();
    }

    /** What to change in one part. */
    @Schema(name = "CorrectedPart")
    public record Part(
            @Schema(
                    description = "The id of the part in the body of the task.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            String id,

            @Schema(
                    description =
                            "All right answers of the part, new ones only from the word bank, or nothing to keep them.")
            List<String> key,

            @Schema(description = "Whether the part is an example, or nothing to keep the mark.")
            Boolean isExample) {

        private static PartCorrection correction(Part part) {
            return part == null ? null : new PartCorrection(part.id(), part.key(), part.isExample());
        }
    }
}
