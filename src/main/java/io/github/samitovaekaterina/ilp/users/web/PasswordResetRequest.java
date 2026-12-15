package io.github.samitovaekaterina.ilp.users.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The form of a new password set by the link from the letter. */
public record PasswordResetRequest(
        @Schema(
                description = "The value from the link in the letter, and an unknown value is refused with the reason "
                        + "unknown.")
        @NotBlank
        @Size(max = 100)
        String value,
        // The rules of a new password are checked by the service: they need the list of leaked passwords.
        @Schema(description = "From 15 to 128 characters, and a password from known leaks is refused.") @NotBlank
        String password) {

    // Without the values: this text may reach the log, and it would carry the password and what opens the link.
    @Override
    public String toString() {
        return "PasswordResetRequest[...]";
    }
}
