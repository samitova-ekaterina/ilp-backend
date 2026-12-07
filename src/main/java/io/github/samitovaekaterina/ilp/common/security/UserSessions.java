package io.github.samitovaekaterina.ilp.common.security;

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
}
