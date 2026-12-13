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

/** Joining a group by the code of its invitation: the count of codes, the rules of the form and the event log. */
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
     * Counts every code, one of the wrong form too: codes in a row without joining bring a pause, refused and written
     * to the event log. Refuses a code of no invitation, the teacher of the group, a revoked invitation and one whose
     * time has passed.
     */
    public InvitationPreview preview(SignedInUser person, String code) {
        count(person);
        List<Violation> faults = new ArrayList<>();
        String stored = storedCode(code, faults);
        refuseTheFaults(faults);
        return learningLinks.preview(person.id(), stored);
    }

    /**
     * Counts the code as the preview does; a new membership clears the count and is written to the event log. A name
     * sent is saved to the account; while the account has no name, the form must bring one. The person learns from now
     * on, and the other sessions of the person get the role at their next request. Refuses as the preview does; a
     * session whose sign-in data the account no longer has is refused and written to the event log.
     */
    public Membership join(SignedInUser person, RequestSession session, String code, String displayName) {
        count(person);
        List<Violation> faults = new ArrayList<>();
        String stored = storedCode(code, faults);
        String name = displayName == null ? null : DisplayName.checked(StudyGroups.DISPLAY_NAME, displayName, faults);
        refuseTheFaults(faults);
        Membership membership = learningLinks.join(person.id(), session, stored, name);
        // After the operation: a membership that was not saved neither clears the count nor gets into the log.
        if (membership.created()) {
            attempts.forget(person.email());
            EVENTS.event(GROUP_JOIN, person.id());
        }
        if (membership.newLearner() != null) {
            learning.announce(membership.newLearner(), session);
        }
        return membership;
    }

    // Before the code is read: requests that come at once cannot all be checked before the first of them is counted.
    private void count(SignedInUser person) {
        Optional<Duration> pause = attempts.count(person.email());
        if (pause.isPresent()) {
            EVENTS.refusal(INVITATION_CODE, ErrorCode.TOO_MANY_ATTEMPTS, person.id());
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
