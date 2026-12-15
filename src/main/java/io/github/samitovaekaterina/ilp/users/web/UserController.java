package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.FormFaults;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.users.service.ProfileService;
import io.github.samitovaekaterina.ilp.users.service.RegistrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Registration and what a signed-in user sees about the own account. */
@RestController
@Tag(name = "Users")
@RequestMapping("/api/v1/users")
public class UserController {

    static final String ADDRESS_OF_ME = "/api/v1/users/me";

    private final RegistrationService registrationService;

    private final ProfileService profileService;

    private final SessionSignIn sessionSignIn;

    public UserController(
            RegistrationService registrationService, ProfileService profileService, SessionSignIn sessionSignIn) {
        this.registrationService = registrationService;
        this.profileService = profileService;
        this.sessionSignIn = sessionSignIn;
    }

    // The annotation tells the API description the code of the answer; the answer itself is built below.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "The account is created and the user is signed in.")
    @Refuses({ErrorCode.BAD_REQUEST, ErrorCode.EMAIL_TAKEN, ErrorCode.TOO_MANY_ATTEMPTS})
    @Operation(
            summary = "Register",
            description = "Creates the account with its consents and signs the user in at once. The earlier session "
                    + "of this browser ends, and the anti-forgery token is replaced. A letter with the confirmation "
                    + "link follows. When the address is taken, its owner gets a letter about the attempt.")
    public ResponseEntity<Void> register(
            @Valid @RequestBody RegistrationRequest body,
            BindingResult checkOfTheForm,
            HttpServletRequest request,
            HttpServletResponse response) {
        // The faults of the form are not answered at once: the service adds its rules, and one answer names all.
        SessionStart start = registrationService.register(body.toCommand(), FormFaults.of(checkOfTheForm));
        // The user works at once after registration, without a separate sign-in.
        sessionSignIn.signIn(start, request, response);
        return ResponseEntity.created(URI.create(ADDRESS_OF_ME)).build();
    }

    // The roles are the ones collected at sign-in and kept in the session; the rest is read from the database.
    @GetMapping("/me")
    @ApiResponse(responseCode = "200", description = "The account of the signed-in user.")
    @Refuses({})
    @Operation(
            summary = "Show the signed-in user",
            description = "Returns the e-mail address and its confirmation, the name, the roles and the settings of "
                    + "the signed-in user.")
    public MeResponse findMe(Authentication authentication) {
        SignedInUser signedIn = SignedInUser.from(authentication);
        return MeResponse.from(profileService.findProfile(signedIn.id()), signedIn.roles());
    }
}
