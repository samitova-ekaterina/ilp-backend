package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.users.service.PasswordReset;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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
    @ApiResponse(responseCode = "204", description = "The request is taken, whether or not an account has the address.")
    @Refuses({ErrorCode.BAD_REQUEST, ErrorCode.TOO_MANY_ATTEMPTS})
    @Operation(
            summary = "Ask for a letter to reset a forgotten password",
            description = "Requests a letter with a link to set a new password. The letter goes only to a confirmed "
                    + "address of an account. The answer is the same for any address and does not tell whether an "
                    + "account has it. The answer does not wait for the letter.")
    public void sendPasswordResetLetter(@Valid @RequestBody PasswordResetLetterRequest body) {
        passwordReset.sendLetterTo(body.email());
    }

    @PostMapping("/api/v1/password-resets")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The password is changed, and every session has ended.")
    @Refuses({ErrorCode.BAD_REQUEST, ErrorCode.LINK_EXPIRED, ErrorCode.LINK_USED})
    @Operation(
            summary = "Set a new password by the link from the letter",
            description = "Changes the password of the account that the link was sent for. A link works once, and no "
                    + "sign-in is needed. Every session of the user ends, and the pause of sign-in is lifted. A letter "
                    + "about the change goes to the address of the account.")
    public void setNewPassword(@Valid @RequestBody PasswordResetRequest body) {
        passwordReset.setNewPassword(body.value(), body.password());
    }
}
