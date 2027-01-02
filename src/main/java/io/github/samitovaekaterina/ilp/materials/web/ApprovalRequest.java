package io.github.samitovaekaterina.ilp.materials.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** What to approve in a material. */
// The word is checked by the service, which names an unknown one as any other form does.
public record ApprovalRequest(
        @Schema(description = "One of the words all and ready, or nothing for all.")
        String mode) {}
