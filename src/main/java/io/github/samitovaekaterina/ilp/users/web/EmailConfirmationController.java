package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.users.service.EmailConfirmation;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The confirmation of the e-mail address: by the link from the letter, and one more letter on request. */
@RestController
@Tag(name = "E-mail confirmation")
public class EmailConfirmationController {

    private final EmailConfirmation emailConfirmation;

    public EmailConfirmationController(EmailConfirmation emailConfirmation) {
        this.emailConfirmation = emailConfirmation;
    }

    // Open without sign-in: a link from a letter is often opened where the user is not signed in.
    @PostMapping("/api/v1/email-confirmations")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Refuses({ErrorCode.BAD_REQUEST, ErrorCode.LINK_EXPIRED, ErrorCode.LINK_USED})
    @Operation(
            summary = "Confirm the e-mail address",
            description = "By the value from the link of the letter; a link works once. A used or replaced link is "
                    + "answered 409 auth.link-used, an expired one 409 auth.link-expired, and a value from no letter "
                    + "gets the reason unknown of the field value; the confirmation is written to the event log.")
    public void confirmEmail(@Valid @RequestBody EmailConfirmationRequest body) {
        emailConfirmation.confirm(body.value());
    }

    @PostMapping("/api/v1/email-confirmation-letters")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Refuses({ErrorCode.EMAIL_ALREADY_CONFIRMED, ErrorCode.TOO_MANY_ATTEMPTS})
    @Operation(
            summary = "Send the confirmation letter again",
            description = "A new letter for a signed-in person whose address is not confirmed; the earlier links stop "
                    + "working. A confirmed address is answered 409 user.email-already-confirmed, repeated requests "
                    + "429.")
    public void sendConfirmationLetterAgain(Authentication authentication) {
        emailConfirmation.sendAgain(SignedInUser.from(authentication).id());
    }
}
