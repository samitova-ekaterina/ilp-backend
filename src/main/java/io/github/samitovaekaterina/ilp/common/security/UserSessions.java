package io.github.samitovaekaterina.ilp.common.security;

import java.util.Map;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Component;

/** The sessions of one person on all devices: the session store files them under the name of the signed-in user. */
@Component
public class UserSessions {

    private final FindByIndexNameSessionRepository<? extends Session> sessions;

    public UserSessions(FindByIndexNameSessionRepository<? extends Session> sessions) {
        this.sessions = sessions;
    }

    /** Closes every session of the user: the next request from any device is not signed in. */
    public void closeAll(Long userId) {
        for (String sessionId :
                sessions.findByPrincipalName(SignedInUser.nameOf(userId)).keySet()) {
            sessions.deleteById(sessionId);
        }
    }

    /** Closes the sessions of the user on the other devices; the session with this id goes on. */
    public void closeOthers(Long userId, String sessionToKeep) {
        for (String sessionId :
                sessions.findByPrincipalName(SignedInUser.nameOf(userId)).keySet()) {
            if (!sessionId.equals(sessionToKeep)) {
                sessions.deleteById(sessionId);
            }
        }
    }

    /**
     * Puts changed data of the user, such as a new role, into the sessions on the other devices: their next request
     * already sees it. The session of the request itself is refreshed by the sign-in of the application.
     */
    public void refreshOthers(SignedInUser user, String sessionOfTheRequest) {
        refreshOthers(sessions, user, sessionOfTheRequest);
    }

    // A method of its own: saving a session needs the exact type of the sessions of this store.
    private static <S extends Session> void refreshOthers(
            FindByIndexNameSessionRepository<S> sessions, SignedInUser user, String sessionOfTheRequest) {
        for (Map.Entry<String, S> found :
                sessions.findByPrincipalName(user.getName()).entrySet()) {
            if (!found.getKey().equals(sessionOfTheRequest)) {
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(user.toAuthentication());
                S session = found.getValue();
                session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
                sessions.save(session);
            }
        }
    }
}
