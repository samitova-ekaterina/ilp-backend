package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.security.UserSessions;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The role of a learner: a person who joins a group learns from then on, without signing in again. */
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
     * Only inside an operation of the caller, so the mark is kept or dropped together with what that operation saves.
     * The answer is the person with the role of a learner, and empty when the account learns already. A session whose
     * sign-in data the account no longer has is refused and written to the event log.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<SignedInUser> begin(Long userId, RequestSession session) {
        return accounts.startLearning(userId, session.signInMark()).map(SignedInUsers::of);
    }

    /**
     * After the operation that has begun the role: writes the event to the log, and the other sessions of the person
     * get the role at their next request.
     */
    public void announce(SignedInUser learner, RequestSession session) {
        EVENTS.event(LEARNING_START, learner.id());
        userSessions.refreshOthers(learner, session.id());
    }

    /**
     * The switch "I learn": an operation of its own, then the announcement. The answer is the person with the role of a
     * learner, and empty when the account learns already: then nothing is written to the log. A session whose sign-in
     * data the account no longer has is refused and written to the event log.
     */
    public Optional<SignedInUser> start(Long userId, RequestSession session) {
        Optional<SignedInUser> learner =
                accounts.startLearning(userId, session.signInMark()).map(SignedInUsers::of);
        learner.ifPresent(newLearner -> announce(newLearner, session));
        return learner;
    }
}
