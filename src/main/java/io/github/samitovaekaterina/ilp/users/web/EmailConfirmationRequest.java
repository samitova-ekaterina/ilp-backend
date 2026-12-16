package io.github.samitovaekaterina.ilp.users.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The value from the link in the confirmation letter. */
public record EmailConfirmationRequest(
        @Schema(
                description = "The value from the link in the letter, and an unknown value is refused with the reason "
                        + "unknown.")
        @NotBlank
        @Size(max = 100)
        String value) {

    // Without the value: this text may reach the log, and the value opens the link.
    @Override
    public String toString() {
        return "EmailConfirmationRequest[...]";
    }
}
