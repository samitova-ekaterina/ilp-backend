package io.github.samitovaekaterina.ilp.users.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** The form of the change of the own password: the current password and the new one. */
public record PasswordChangeRequest(
        @Schema(description = "A wrong current password is refused with the reason incorrect.") @NotBlank
        String currentPassword,
        // The rules of a new password are checked by the service: they need the list of leaked passwords.
        @Schema(description = "From 15 to 128 characters, and a password from known leaks is refused.") @NotBlank
        String password) {

    // Without the values: this text may reach the log, and it would carry both passwords.
    @Override
    public String toString() {
        return "PasswordChangeRequest[...]";
    }
}
