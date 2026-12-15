package io.github.samitovaekaterina.ilp.groups.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.users.service.DisplayName;
import io.github.samitovaekaterina.ilp.users.service.InvitationCodeAttempts;
import io.github.samitovaekaterina.ilp.users.service.Learning;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Joining a group by an invitation code: the count of codes, the rules of the form and the event log. */
@Service
public class GroupJoining {

    static final String INVITATION_CODE = "invitation-code";

    static final String GROUP_JOIN = "group-join";

    private static final EventLog EVENTS = EventLog.of(GroupJoining.class);

    private final LearningLinks learningLinks;

    private final InvitationCodeAttempts attempts;

    private final Learning learning;

    public GroupJoining(LearningLinks learningLinks, InvitationCodeAttempts attempts, Learning learning) {
        this.learningLinks = learningLinks;
        this.attempts = attempts;
        this.learning = learning;
    }

    /**
     * Shows the group of an invitation by its code, before joining. Counts every code, also an empty one or one of the
     * wrong form. Codes in a row without joining bring a pause. Refuses a request during the pause and writes the
     * refusal to the event log. Refuses a code of no invitation, the teacher of the group, a revoked invitation and one
     * whose time has passed.
     */
    public InvitationPreview preview(SignedInUser user, String code) {
        count(user);
        List<Violation> faults = new ArrayList<>();
        String stored = storedCode(code, faults);
        refuseTheFaults(faults);
        return learningLinks.preview(user.id(), stored);
    }

    /**
     * Makes the user a member of the group of the invitation. Refuses as the preview does, after counting the code. A
     * returning learner keeps the same learning link, with the time away as a break. Requires a name while the account
     * has none and saves a name sent. Only a new membership is written to the event log and clears the count. Gives a
     * user who did not learn before the role of a learner, as {@link Learning#begin} and {@link Learning#announce} do.
     */
    public Membership join(SignedInUser user, RequestSession session, String code, String displayName) {
        count(user);
        List<Violation> faults = new ArrayList<>();
        String stored = storedCode(code, faults);
        String name = displayName == null ? null : DisplayName.checked(StudyGroups.DISPLAY_NAME, displayName, faults);
        refuseTheFaults(faults);
        Membership membership = learningLinks.join(user.id(), session, stored, name);
        // After the operation: a membership that was not saved neither clears the count nor gets into the log.
        if (membership.created()) {
            attempts.forget(user.email());
            EVENTS.event(GROUP_JOIN, user.id());
        }
        if (membership.newLearner() != null) {
            learning.announce(membership.newLearner(), session);
        }
        return membership;
    }

    // Before the code is read: requests that come at once cannot all be checked before the first of them is counted.
    private void count(SignedInUser user) {
        Optional<Duration> pause = attempts.count(user.email());
        if (pause.isPresent()) {
            EVENTS.refusal(INVITATION_CODE, ErrorCode.TOO_MANY_ATTEMPTS, user.id());
            throw new RefusalException(ErrorCode.TOO_MANY_ATTEMPTS, pause.get());
        }
    }

    // Spaces, hyphens and small letters are forgiven; an empty code is not filled in, any other form is no code.
    private static String storedCode(String typed, List<Violation> faults) {
        String code = RandomCodes.normalize(typed);
        if (code.isEmpty()) {
            faults.add(new Violation(LearningLinks.CODE, TeacherGroups.NOT_BLANK));
        } else if (!RandomCodes.isInvitationCode(code)) {
            faults.add(new Violation(LearningLinks.CODE, TeacherGroups.UNKNOWN));
        }
        return code;
    }

    private static void refuseTheFaults(List<Violation> faults) {
        if (!faults.isEmpty()) {
            throw new InvalidInputException(faults);
        }
    }
}
