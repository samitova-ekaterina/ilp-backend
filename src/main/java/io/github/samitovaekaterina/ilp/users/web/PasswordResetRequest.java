package io.github.samitovaekaterina.ilp.users.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// The rules of a new password are checked by the service: they need the list of leaked passwords.
public record PasswordResetRequest(
        @NotBlank @Size(max = 100) String value, @NotBlank String password) {

    // Without the values: this text may reach the log, and it would carry the password and what opens the link.
    @Override
    public String toString() {
        return "PasswordResetRequest[...]";
    }
}
