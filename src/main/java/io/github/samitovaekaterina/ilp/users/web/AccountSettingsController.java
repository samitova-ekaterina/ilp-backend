package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.users.service.EmailCorrection;
import io.github.samitovaekaterina.ilp.users.service.PasswordChange;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// What a signed-in person changes in the own account. The session of the request goes on after every change here.
@RestController
@RequestMapping("/api/v1/users/me")
public class AccountSettingsController {

    private final PasswordChange passwordChange;

    private final EmailCorrection emailCorrection;

    private final SessionSignIn sessionSignIn;

    public AccountSettingsController(
            PasswordChange passwordChange, EmailCorrection emailCorrection, SessionSignIn sessionSignIn) {
        this.passwordChange = passwordChange;
        this.emailCorrection = emailCorrection;
        this.sessionSignIn = sessionSignIn;
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(
            @Valid @RequestBody PasswordChangeRequest body, Authentication authentication, HttpServletRequest request) {
        passwordChange.change(
                SignedInUser.from(authentication).id(),
                body.currentPassword(),
                body.password(),
                request.getSession().getId());
    }

    @PutMapping("/email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void correctEmail(
            @Valid @RequestBody EmailCorrectionRequest body,
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        SignedInUser corrected = emailCorrection.correct(
                SignedInUser.from(authentication).id(),
                body.currentPassword(),
                body.email(),
                request.getSession().getId());
        // The session remembers the address of the person, so it gets the new one.
        sessionSignIn.refresh(corrected, request, response);
    }
}
