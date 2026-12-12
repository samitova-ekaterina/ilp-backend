package io.github.samitovaekaterina.ilp.users.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The form of the request for a letter to reset a forgotten password. */
public record PasswordResetLetterRequest(
        @NotBlank @Email @Size(max = 254) String email) {

    // Without the value: this text may reach the log, and it would carry the e-mail.
    @Override
    public String toString() {
        return "PasswordResetLetterRequest[...]";
    }
}
