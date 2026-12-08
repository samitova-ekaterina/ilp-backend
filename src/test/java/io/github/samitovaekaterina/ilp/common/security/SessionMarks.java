package io.github.samitovaekaterina.ilp.common.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;

/** The mark of the password in a session, for tests outside this package: they need not know how it is kept. */
public final class SessionMarks {

    private SessionMarks() {}

    /** The mark the session keeps, or null when it keeps none. */
    public static String keptBy(HttpSession session) {
        return (String) session.getAttribute(PasswordMarkFilter.SESSION_ATTRIBUTE);
    }

    /**
     * Writes a session into the session store the way the sign-in of the application leaves it, and returns the
     * cookie a browser would hold for it: for a test that puts its own steps between the check of a password and
     * the beginning of the session. A start without a mark leaves a session without one.
     */
    public static <S extends Session> Cookie beginStored(SessionRepository<S> store, SessionStart start) {
        S session = store.createSession();
        session.setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(start.user().toAuthentication()));
        if (start.passwordMark() != null) {
            session.setAttribute(PasswordMarkFilter.SESSION_ATTRIBUTE, start.passwordMark());
        }
        store.save(session);
        // The session cookie carries the id in Base64: this is how Spring Session writes it.
        return new Cookie(
                "SESSION", Base64.getEncoder().encodeToString(session.getId().getBytes(StandardCharsets.UTF_8)));
    }
}
