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
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Compares a session with its account on every request. A session let in by a password or an address the account no
 * longer has is ended: closing the sessions at such a change is not enough, a sign-in that checked the old data may
 * create its session a moment later. A session whose roles have fallen behind gets the roles of the account.
 */
final class SessionCheckFilter extends OncePerRequestFilter {

    /** Under this name a session keeps the mark of the sign-in data its person was let in by. */
    static final String SESSION_ATTRIBUTE = "ilp.sign-in-mark";

    static final String SESSION_CHECK = "session-check";

    private static final EventLog EVENTS = EventLog.of(SessionCheckFilter.class);

    private final AccountsOfSessions accounts;

    SessionCheckFilter(AccountsOfSessions accounts) {
        this.accounts = accounts;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        // A person is signed in only through a session: without one there is no account to compare with.
        if (session != null && authentication != null && authentication.getPrincipal() instanceof SignedInUser user) {
            Optional<SessionStart> current = accounts.current(user.id());
            // A session without a mark was begun before the marks appeared: it is ended like one with an old mark.
            if (current.isEmpty() || !current.get().signInMark().equals(session.getAttribute(SESSION_ATTRIBUTE))) {
                EVENTS.refusal(SESSION_CHECK, ErrorCode.UNAUTHENTICATED, user.id());
                session.invalidate();
                // The rest of the request sees a visitor: a closed address answers 401, an open one as to anyone.
                SecurityContextHolder.clearContext();
            } else if (!current.get().user().equals(user)) {
                // A sign-in that met a new role may have saved its session after the role reached the other sessions.
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(current.get().user().toAuthentication());
                SecurityContextHolder.setContext(context);
                session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
            }
        }
        chain.doFilter(request, response);
    }
}
