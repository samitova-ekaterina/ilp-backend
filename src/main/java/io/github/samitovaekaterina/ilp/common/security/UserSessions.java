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

    public void closeAll(Long userId) {
        for (String sessionId :
                sessions.findByPrincipalName(SignedInUser.nameOf(userId)).keySet()) {
            sessions.deleteById(sessionId);
        }
    }

    public void closeOthers(Long userId, String sessionToKeep) {
        for (String sessionId :
                sessions.findByPrincipalName(SignedInUser.nameOf(userId)).keySet()) {
            if (!sessionId.equals(sessionToKeep)) {
                sessions.deleteById(sessionId);
            }
        }
    }

    /** The session of the request is left as it is. */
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
