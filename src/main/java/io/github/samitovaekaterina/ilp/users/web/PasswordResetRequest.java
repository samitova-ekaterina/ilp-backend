package io.github.samitovaekaterina.ilp.users.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The form of a new password set by the link from the letter. */
public record PasswordResetRequest(
        @NotBlank @Size(max = 100) String value,
        // The rules of a new password are checked by the service: they need the list of leaked passwords.
        @NotBlank String password) {

    // Without the values: this text may reach the log, and it would carry the password and what opens the link.
    @Override
    public String toString() {
        return "PasswordResetRequest[...]";
    }
}
