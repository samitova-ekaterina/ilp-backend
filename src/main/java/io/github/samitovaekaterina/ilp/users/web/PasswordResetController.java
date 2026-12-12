package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.users.service.PasswordReset;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A forgotten password: a letter with a link, and a new password set by that link. */
// Both addresses are open without sign-in: a person who has forgotten the password cannot sign in.
@RestController
public class PasswordResetController {

    private final PasswordReset passwordReset;

    public PasswordResetController(PasswordReset passwordReset) {
        this.passwordReset = passwordReset;
    }

    // The answer is the same for any address: it does not tell whether an account with the address exists.
    @PostMapping("/api/v1/password-reset-letters")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sendPasswordResetLetter(@Valid @RequestBody PasswordResetLetterRequest body) {
        passwordReset.sendLetterTo(body.email());
    }

    @PostMapping("/api/v1/password-resets")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setNewPassword(@Valid @RequestBody PasswordResetRequest body) {
        passwordReset.setNewPassword(body.value(), body.password());
    }
}
