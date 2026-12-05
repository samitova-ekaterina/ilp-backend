package io.github.samitovaekaterina.ilp.common.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.csrf.CsrfLogoutHandler;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

/** Ends the session of the current request: what the ready sign-out of Spring Security does. */
@Component
public class SessionSignOut {

    // Closes the session on the server and forgets who was signed in; the session store then clears the cookie.
    private final LogoutHandler session = new SecurityContextLogoutHandler();

    private final LogoutHandler antiForgery;

    public SessionSignOut(CsrfTokenRepository antiForgeryTokens) {
        this.antiForgery = new CsrfLogoutHandler(antiForgeryTokens);
    }

    public void signOut(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        session.logout(request, response, authentication);
        // The token of the signed-in user is dropped; the next answer of the server brings a new one.
        antiForgery.logout(request, response, authentication);
    }
}
