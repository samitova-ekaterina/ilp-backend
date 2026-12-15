package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.FormFaults;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.users.service.EmailCorrection;
import io.github.samitovaekaterina.ilp.users.service.Learning;
import io.github.samitovaekaterina.ilp.users.service.PasswordChange;
import io.github.samitovaekaterina.ilp.users.service.ProfileService;
import io.github.samitovaekaterina.ilp.users.service.StatisticsConsent;
import io.github.samitovaekaterina.ilp.users.service.Teaching;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** What a signed-in user changes in the own account. */
// The session of the request goes on after every change here.
@RestController
@Tag(name = "Account settings")
@RequestMapping("/api/v1/users/me")
public class AccountSettingsController {

    private final ProfileService profileService;

    private final PasswordChange passwordChange;

    private final EmailCorrection emailCorrection;

    private final Teaching teaching;

    private final Learning learning;

    private final StatisticsConsent statisticsConsent;

    private final SessionSignIn sessionSignIn;

    public AccountSettingsController(
            ProfileService profileService,
            PasswordChange passwordChange,
            EmailCorrection emailCorrection,
            Teaching teaching,
            Learning learning,
            StatisticsConsent statisticsConsent,
            SessionSignIn sessionSignIn) {
        this.profileService = profileService;
        this.passwordChange = passwordChange;
        this.emailCorrection = emailCorrection;
        this.teaching = teaching;
        this.learning = learning;
        this.statisticsConsent = statisticsConsent;
        this.sessionSignIn = sessionSignIn;
    }

    // Only what is sent changes, so the method is PATCH; the changed data are read at the address of "me".
    @PatchMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The fields sent are saved.")
    @Refuses({ErrorCode.BAD_REQUEST})
    @Operation(
            summary = "Change the name, the language or the time zone",
            description = "Changes only the fields that are sent, and the others stay as they were.")
    public void changeProfile(
            @RequestBody ProfileChangeRequest body, Authentication authentication, HttpServletRequest request) {
        profileService.change(
                SignedInUser.from(authentication).id(),
                sessionSignIn.sessionOf(request),
                body.displayName(),
                body.interfaceLanguage(),
                body.timeZone());
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The password is changed.")
    @Refuses({ErrorCode.BAD_REQUEST, ErrorCode.TOO_MANY_ATTEMPTS})
    @Operation(
            summary = "Change the password",
            description = "Changes the password of the signed-in user after a check of the current one. The session "
                    + "of this request goes on, and the other sessions end. A letter about the change goes to the "
                    + "address of the account.")
    public void changePassword(
            @Valid @RequestBody PasswordChangeRequest body,
            BindingResult checkOfTheForm,
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        // The faults of the form are not answered at once: the service adds its rules, and one answer names all.
        SessionStart withTheNewPassword = passwordChange.change(
                SignedInUser.from(authentication).id(),
                body.currentPassword(),
                body.password(),
                sessionSignIn.sessionOf(request),
                FormFaults.of(checkOfTheForm));
        // The session of this request goes on, so it is let in by the new password from now on.
        sessionSignIn.continueWith(withTheNewPassword, request, response);
    }

    @PutMapping("/email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The new address is saved and waits for confirmation.")
    @Refuses({
        ErrorCode.BAD_REQUEST,
        ErrorCode.EMAIL_TAKEN,
        ErrorCode.EMAIL_ALREADY_CONFIRMED,
        ErrorCode.TOO_MANY_ATTEMPTS
    })
    @Operation(
            summary = "Correct an unconfirmed e-mail address",
            description = "Replaces the e-mail address of the account while it is not confirmed. A confirmation "
                    + "letter goes to the new address, and the earlier links stop working. The session of this "
                    + "request goes on, and the other sessions end.")
    public void correctEmail(
            @Valid @RequestBody EmailCorrectionRequest body,
            BindingResult checkOfTheForm,
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        // As above: a wrong current password is named together with the faults of the form.
        SessionStart withTheNewAddress = emailCorrection.correct(
                SignedInUser.from(authentication).id(),
                body.currentPassword(),
                body.email(),
                sessionSignIn.sessionOf(request),
                FormFaults.of(checkOfTheForm));
        // The session goes on with the new address, and the other sessions are let in by the earlier one no more.
        sessionSignIn.continueWith(withTheNewAddress, request, response);
    }

    // Without a body: the mark is only switched on. A second request changes nothing.
    @PutMapping("/teaching")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The user has the role of a teacher.")
    @Refuses({})
    @Operation(
            summary = "Start teaching",
            description = "Gives the role of a teacher to the signed-in user. Only an adult can get this role. A "
                    + "second request changes nothing. This session gets the role at once, and the other sessions "
                    + "at their next request.")
    public void startTeaching(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        SignedInUser teacher = teaching.start(SignedInUser.from(authentication).id(), sessionSignIn.sessionOf(request));
        // The session of this request gets the new role at once, the other sessions of the user got it above.
        sessionSignIn.refresh(teacher, request, response);
    }

    // Without a body, as the switch "I teach": a second request changes nothing.
    @PutMapping("/learning")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The user has the role of a learner.")
    @Refuses({})
    @Operation(
            summary = "Start learning",
            description = "Gives the role of a learner to the signed-in user of any age group. A second request "
                    + "changes nothing. This session gets the role at once, and the other sessions at their next "
                    + "request.")
    public void startLearning(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        // This session gets the new role at once; the other sessions of the user got it in the service.
        learning.start(SignedInUser.from(authentication).id(), sessionSignIn.sessionOf(request))
                .ifPresent(learner -> sessionSignIn.refresh(learner, request, response));
    }

    // One address for the switch in the settings and for the question asked anew when a user comes of age.
    @PutMapping("/statistics-consent")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The answer is saved.")
    @Refuses({ErrorCode.BAD_REQUEST})
    @Operation(
            summary = "Give or withdraw the statistics consent",
            description = "Saves the answer of the signed-in user about the consent to statistics. The consent is "
                    + "given to the policy version in force now. A consent in force already stays as it is. Either "
                    + "answer closes the question asked anew when the user comes of age.")
    public void answerAboutStatistics(
            @Valid @RequestBody StatisticsConsentRequest body,
            Authentication authentication,
            HttpServletRequest request) {
        statisticsConsent.answer(
                SignedInUser.from(authentication).id(), sessionSignIn.sessionOf(request), body.given());
    }
}
