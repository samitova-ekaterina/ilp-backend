package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.users.service.PasswordReset;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A forgotten password: a letter with a link, and a new password set by that link. */
// Both addresses are open without sign-in: a user who has forgotten the password cannot sign in.
@RestController
@Tag(name = "Password reset")
public class PasswordResetController {

    private final PasswordReset passwordReset;

    public PasswordResetController(PasswordReset passwordReset) {
        this.passwordReset = passwordReset;
    }

    // The answer is the same for any address: it does not tell whether an account with the address exists.
    @PostMapping("/api/v1/password-reset-letters")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Refuses({ErrorCode.BAD_REQUEST, ErrorCode.TOO_MANY_ATTEMPTS})
    @Operation(
            summary = "Ask for a letter to reset a forgotten password",
            description = "The answer is the same for any address and does not tell whether an account has it; the "
                    + "letter goes only to a confirmed address of an account and is prepared in the background, so "
                    + "the answer does not wait for it. Repeated requests for an address are answered 429.")
    public void sendPasswordResetLetter(@Valid @RequestBody PasswordResetLetterRequest body) {
        passwordReset.sendLetterTo(body.email());
    }

    @PostMapping("/api/v1/password-resets")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Refuses({ErrorCode.BAD_REQUEST, ErrorCode.LINK_EXPIRED, ErrorCode.LINK_USED})
    @Operation(
            summary = "Set a new password by the link from the letter",
            description = "A link works once: a used or replaced one is answered 409 auth.link-used, an expired one "
                    + "409 auth.link-expired; the password follows the rules of registration. Every session of the "
                    + "person ends, the pause of sign-in is lifted, the owner gets a letter that the password was "
                    + "changed, and the event is written to the log.")
    public void setNewPassword(@Valid @RequestBody PasswordResetRequest body) {
        passwordReset.setNewPassword(body.value(), body.password());
    }
}
