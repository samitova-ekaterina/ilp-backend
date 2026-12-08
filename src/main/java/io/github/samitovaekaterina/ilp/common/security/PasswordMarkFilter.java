package io.github.samitovaekaterina.ilp.common.security;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Ends a session whose person was let in by a password the account no longer has. Closing the sessions at a change of
 * the password is not enough: a sign-in that has checked the old password may create its session a moment later.
 */
final class PasswordMarkFilter extends OncePerRequestFilter {

    /** Under this name a session keeps the mark of the password its person was let in by. */
    static final String SESSION_ATTRIBUTE = "ilp.password-mark";

    static final String SESSION_CHECK = "session-check";

    private static final EventLog EVENTS = EventLog.of(PasswordMarkFilter.class);

    private final PasswordMarks passwordMarks;

    PasswordMarkFilter(PasswordMarks passwordMarks) {
        this.passwordMarks = passwordMarks;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        // A person is signed in only through a session: without one there is no password to ask about.
        if (session != null && authentication != null && authentication.getPrincipal() instanceof SignedInUser user) {
            Optional<String> current = passwordMarks.currentOf(user.id());
            // A session without a mark was begun before the marks appeared: it is ended like one with an old mark.
            if (current.isEmpty() || !current.get().equals(session.getAttribute(SESSION_ATTRIBUTE))) {
                EVENTS.refusal(SESSION_CHECK, ErrorCode.UNAUTHENTICATED, user.id());
                session.invalidate();
                // The rest of the request sees a visitor: a closed address answers 401, an open one as to anyone.
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }
}
