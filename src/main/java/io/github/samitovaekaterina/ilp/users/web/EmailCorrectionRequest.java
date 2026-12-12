package io.github.samitovaekaterina.ilp.users.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The form of the correction of an unconfirmed address: the current password and the new address. */
public record EmailCorrectionRequest(
        @NotBlank String currentPassword,
        @NotBlank @Email @Size(max = 254) String email) {

    // Without the values: this text may reach the log, and it would carry the password and the e-mail.
    @Override
    public String toString() {
        return "EmailCorrectionRequest[...]";
    }
}
