package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.users.service.EmailConfirmation;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The confirmation of the e-mail address: by the link from the letter, and one more letter on request. */
@RestController
public class EmailConfirmationController {

    private final EmailConfirmation emailConfirmation;

    public EmailConfirmationController(EmailConfirmation emailConfirmation) {
        this.emailConfirmation = emailConfirmation;
    }

    // Open without sign-in: a link from a letter is often opened where the person is not signed in.
    @PostMapping("/api/v1/email-confirmations")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmEmail(@Valid @RequestBody EmailConfirmationRequest body) {
        emailConfirmation.confirm(body.value());
    }

    @PostMapping("/api/v1/email-confirmation-letters")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sendConfirmationLetterAgain(Authentication authentication) {
        emailConfirmation.sendAgain(SignedInUser.from(authentication).id());
    }
}
