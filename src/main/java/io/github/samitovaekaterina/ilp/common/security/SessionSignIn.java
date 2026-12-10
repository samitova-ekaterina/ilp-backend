package io.github.samitovaekaterina.ilp.common.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

/** Makes the current request the first request of a signed-in user: what the ready sign-in of Spring Security does. */
@Component
public class SessionSignIn {

    private final SecurityContextRepository contexts = new HttpSessionSecurityContextRepository();

    private final SessionAuthenticationStrategy antiForgery;

    public SessionSignIn(CsrfTokenRepository antiForgeryTokens) {
        this.antiForgery = new CsrfAuthenticationStrategy(antiForgeryTokens);
    }

    public void signIn(SessionStart start, HttpServletRequest request, HttpServletResponse response) {
        // A session begun earlier is closed: a planted id becomes useless, the lifetime counts from this sign-in.
        HttpSession earlier = request.getSession(false);
        if (earlier != null) {
            earlier.invalidate();
        }
        Authentication authentication = start.user().toAuthentication();
        remember(authentication, request, response);
        // Kept apart from the data of the user: refreshing those data must not renew the mark.
        request.getSession().setAttribute(SessionCheckFilter.SESSION_ATTRIBUTE, start.signInMark());
        // The token the visitor had before the sign-in is dropped; the next answer of the server brings a new one.
        antiForgery.onAuthentication(authentication, request, response);
    }

    /** Puts changed data of the signed-in user into the session of this request; the session itself goes on. */
    public void refresh(SignedInUser user, HttpServletRequest request, HttpServletResponse response) {
        remember(user.toAuthentication(), request, response);
    }

    /**
     * The person has changed the password or the address in the session of this request: the session goes on with
     * the new data and the new mark, while the other sessions are let in by the old mark no more.
     */
    public void continueWith(SessionStart start, HttpServletRequest request, HttpServletResponse response) {
        remember(start.user().toAuthentication(), request, response);
        request.getSession().setAttribute(SessionCheckFilter.SESSION_ATTRIBUTE, start.signInMark());
    }

    /** The session of this request; the check of sessions has let the request in, so the session holds a mark. */
    public RequestSession sessionOf(HttpServletRequest request) {
        HttpSession session = request.getSession();
        return new RequestSession(session.getId(), (String) session.getAttribute(SessionCheckFilter.SESSION_ATTRIBUTE));
    }

    private void remember(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }
}
