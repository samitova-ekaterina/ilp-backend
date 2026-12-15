package io.github.samitovaekaterina.ilp.users.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** The form of sign-in: the e-mail address and the password. */
public record SignInRequest(
        @NotBlank String email,
        // The rules of a new password are not checked here: a refusal must not hint at what passwords look like.
        @Schema(description = "A password longer than 128 characters is refused with the reason size.") @NotBlank
        String password) {

    // Without the values: this text may reach the log, and it would carry the password and the e-mail.
    @Override
    public String toString() {
        return "SignInRequest[...]";
    }
}
