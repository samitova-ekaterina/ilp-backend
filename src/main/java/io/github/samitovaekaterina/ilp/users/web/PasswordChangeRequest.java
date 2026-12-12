package io.github.samitovaekaterina.ilp.users.web;

import jakarta.validation.constraints.NotBlank;

/** The form of the change of the own password: the current password and the new one. */
public record PasswordChangeRequest(
        @NotBlank String currentPassword,
        // The rules of a new password are checked by the service: they need the list of leaked passwords.
        @NotBlank String password) {

    // Without the values: this text may reach the log, and it would carry both passwords.
    @Override
    public String toString() {
        return "PasswordChangeRequest[...]";
    }
}
