package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SessionSignOut;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.users.service.SignInService;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sign-in and sign-out: a session begins and ends. */
@RestController
@Tag(name = "Sessions")
@RequestMapping("/api/v1/sessions")
public class SessionController {

    static final String ADDRESS_OF_THE_CURRENT_SESSION = "/api/v1/sessions/current";

    private final SignInService signInService;

    private final SessionSignIn sessionSignIn;

    private final SessionSignOut sessionSignOut;

    public SessionController(SignInService signInService, SessionSignIn sessionSignIn, SessionSignOut sessionSignOut) {
        this.signInService = signInService;
        this.sessionSignIn = sessionSignIn;
        this.sessionSignOut = sessionSignOut;
    }

    // A sign-in creates a session, so the answer is "created" with the address of the session and without a body.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "The session has begun, and its cookie is set.")
    @Refuses({ErrorCode.BAD_REQUEST, ErrorCode.INVALID_CREDENTIALS, ErrorCode.TOO_MANY_ATTEMPTS})
    @Operation(
            summary = "Sign in",
            description = "Signs the user in with the e-mail address and the password and starts a session. The "
                    + "earlier session of this browser ends, and the anti-forgery token is replaced. A user who has "
                    + "come of age is moved to the adults. The consent to statistics given before is withdrawn and "
                    + "asked anew.")
    public ResponseEntity<Void> signIn(
            @Valid @RequestBody SignInRequest body, HttpServletRequest request, HttpServletResponse response) {
        SessionStart start = signInService.signIn(body.email(), body.password());
        sessionSignIn.signIn(start, request, response);
        return ResponseEntity.created(URI.create(ADDRESS_OF_THE_CURRENT_SESSION))
                .build();
    }

    // Only the session of this request is closed; the answer has no body and sends the browser nowhere.
    @DeleteMapping("/current")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The session has ended, and its cookie is cleared.")
    @Refuses({})
    @Operation(
            summary = "Sign out",
            description = "Ends the session of this request and replaces the anti-forgery token. The other devices "
                    + "of the user stay signed in.")
    public void signOut(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        sessionSignOut.signOut(request, response, authentication);
    }
}
