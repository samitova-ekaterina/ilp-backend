package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.security.UserSessions;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The role of a learner: a user who joins a group learns from then on, without signing in again. */
@Service
public class Learning {

    static final String LEARNING_START = "learning-start";

    private static final EventLog EVENTS = EventLog.of(Learning.class);

    private final Accounts accounts;

    private final UserSessions userSessions;

    public Learning(Accounts accounts, UserSessions userSessions) {
        this.accounts = accounts;
        this.userSessions = userSessions;
    }

    /**
     * Gives the user the role of a learner within an operation of the caller. The mark is kept or dropped together with
     * what that operation saves. Returns empty when the account learns already. Refuses a session whose sign-in data
     * the account no longer has and writes the refusal to the event log.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<SignedInUser> begin(Long userId, RequestSession session) {
        return accounts.startLearning(userId, session.signInMark()).map(SignedInUsers::of);
    }

    /**
     * Announces the new role of a learner. Only after the operation that has begun the role. Writes the start of
     * learning to the event log. The other sessions of the user get the role at their next request.
     */
    public void announce(SignedInUser learner, RequestSession session) {
        EVENTS.event(LEARNING_START, learner.id());
        userSessions.refreshOthers(learner, session.id());
    }

    /**
     * Gives the user the role of a learner. Only outside any operation. Writes the start of learning to the event log.
     * The other sessions of the user get the role at their next request. Returns empty when the account learns already,
     * and then writes nothing. Refuses a session whose sign-in data the account no longer has and writes the refusal to
     * the event log.
     */
    public Optional<SignedInUser> start(Long userId, RequestSession session) {
        Optional<SignedInUser> learner =
                accounts.startLearning(userId, session.signInMark()).map(SignedInUsers::of);
        learner.ifPresent(newLearner -> announce(newLearner, session));
        return learner;
    }
}
