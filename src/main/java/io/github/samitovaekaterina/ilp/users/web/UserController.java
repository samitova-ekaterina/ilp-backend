package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.users.service.RegistrationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    static final String ADDRESS_OF_ME = "/api/v1/users/me";

    private final RegistrationService registrationService;

    private final SessionSignIn sessionSignIn;

    public UserController(RegistrationService registrationService, SessionSignIn sessionSignIn) {
        this.registrationService = registrationService;
        this.sessionSignIn = sessionSignIn;
    }

    // The annotation tells the API description the code of the answer; the answer itself is built below.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Void> register(
            @Valid @RequestBody RegistrationRequest body, HttpServletRequest request, HttpServletResponse response) {
        SignedInUser user = registrationService.register(body.toCommand());
        // The person works at once after registration, without a separate sign-in.
        sessionSignIn.signIn(user, request, response);
        return ResponseEntity.created(URI.create(ADDRESS_OF_ME)).build();
    }
}
