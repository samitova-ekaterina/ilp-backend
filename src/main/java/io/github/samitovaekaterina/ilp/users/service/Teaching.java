package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.security.UserSessions;
import org.springframework.stereotype.Service;

/** The switch "I teach" in the settings: an adult becomes a teacher without signing in again. */
@Service
public class Teaching {

    static final String TEACHING_START = "teaching-start";

    private static final EventLog EVENTS = EventLog.of(Teaching.class);

    private final Accounts accounts;

    private final UserSessions userSessions;

    public Teaching(Accounts accounts, UserSessions userSessions) {
        this.accounts = accounts;
        this.userSessions = userSessions;
    }

    /**
     * Refuses a person from the 14-17 group and a session whose sign-in data the account no longer has. Writes the
     * event to the log; the other sessions of the person get the role at their next request.
     */
    public SignedInUser start(Long userId, RequestSession session) {
        SignedInUser teacher = SignedInUsers.of(accounts.startTeaching(userId, session.signInMark()));
        EVENTS.event(TEACHING_START, userId);
        // The other devices of the person see the role at their next request, without a new sign-in.
        userSessions.refreshOthers(teacher, session.id());
        return teacher;
    }
}
