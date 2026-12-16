package io.github.samitovaekaterina.ilp.groups.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.groups.model.Invitation;
import io.github.samitovaekaterina.ilp.groups.model.StudyGroup;
import io.github.samitovaekaterina.ilp.groups.repository.InvitationRepository;
import io.github.samitovaekaterina.ilp.groups.repository.StudyGroupRepository;
import io.github.samitovaekaterina.ilp.users.service.Accounts;
import io.github.samitovaekaterina.ilp.users.service.DisplayName;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The groups and their invitations in the database: each method is one operation; a change locks its row first. */
@Service
public class StudyGroups {

    static final String GROUP_ACCESS = "group-access";

    static final String DISPLAY_NAME = "displayName";

    private static final EventLog EVENTS = EventLog.of(StudyGroups.class);

    private final StudyGroupRepository groups;

    private final InvitationRepository invitations;

    private final Accounts accounts;

    private final RandomCodes randomCodes;

    private final GroupSettings settings;

    private final Clock clock;

    public StudyGroups(
            StudyGroupRepository groups,
            InvitationRepository invitations,
            Accounts accounts,
            RandomCodes randomCodes,
            GroupSettings settings,
            Clock clock) {
        this.groups = groups;
        this.invitations = invitations;
        this.accounts = accounts;
        this.randomCodes = randomCodes;
        this.settings = settings;
        this.clock = clock;
    }

    /**
     * Creates a group with its first invitation, in one operation. Saves a name sent to the account of the teacher,
     * under the lock of the account. Refuses with the given faults of the form and a missing name in one answer, and
     * then saves nothing. Refuses a session whose sign-in data the account no longer has and writes the refusal to the
     * event log.
     */
    @Transactional
    GroupAndInvitation create(Long teacherId, String sessionMark, NewGroup group, List<Violation> faultsOfTheForm) {
        String nameOfTheTeacher = accounts.displayNameAfter(teacherId, sessionMark, group.teacherName());
        List<Violation> faults = new ArrayList<>(faultsOfTheForm);
        // A wrong name that was sent is named already; with no name at all the form had to bring one.
        if (nameOfTheTeacher == null
                && faults.stream().noneMatch(fault -> fault.field().equals(DISPLAY_NAME))) {
            faults.add(DisplayName.missing(DISPLAY_NAME));
        }
        if (!faults.isEmpty()) {
            throw new InvalidInputException(faults);
        }
        // Read after the wait for the account, as the moments of its changes are.
        Instant now = clock.instant();
        String publicCode = randomCodes.free(randomCodes::publicCode, groups::existsByPublicCode);
        StudyGroup saved =
                groups.save(new StudyGroup(group.name(), teacherId, group.studyLanguageId(), publicCode, now));
        return new GroupAndInvitation(saved, invitations.save(newInvitation(saved.getId(), now)));
    }

    @Transactional(readOnly = true)
    List<StudyGroup> ownGroups(Long teacherId) {
        return groups.findByTeacherUserIdOrderByCreatedAtAscIdAsc(teacherId);
    }

    /**
     * Gives a group of the teacher with its invitation that is not revoked. Refuses a group of another teacher as a
     * missing one and writes the attempt to the event log.
     */
    @Transactional(readOnly = true)
    GroupAndInvitation ownGroup(Long teacherId, String publicCode) {
        StudyGroup group = groups.findByPublicCodeAndTeacherUserId(publicCode, teacherId)
                .orElseThrow(() -> notOwn(teacherId, publicCode));
        return new GroupAndInvitation(
                group,
                invitations.findByStudyGroupIdAndRevokedAtIsNull(group.getId()).orElse(null));
    }

    /**
     * Gives the number of a group of the teacher, for an operation that locks the group itself. Refuses a group of
     * another teacher as a missing one and writes the attempt to the event log.
     */
    @Transactional(readOnly = true)
    Long ownGroupId(Long teacherId, String publicCode) {
        return groups.findIdByPublicCodeAndTeacherUserId(publicCode, teacherId)
                .orElseThrow(() -> notOwn(teacherId, publicCode));
    }

    /**
     * Gives a group of the teacher a new name. Expects the name checked by the rule of DisplayName. Refuses a group of
     * another teacher as a missing one and writes the attempt to the event log.
     */
    @Transactional
    void rename(Long teacherId, String publicCode, String name) {
        lockOwn(teacherId, publicCode).rename(name);
    }

    /**
     * Gives a group of the teacher a new invitation. Revokes the invitation that is not revoked yet, in the same
     * operation. Refuses a group of another teacher as a missing one and writes the attempt to the event log.
     */
    @Transactional
    Invitation renewInvitation(Long teacherId, String publicCode) {
        StudyGroup group = lockOwn(teacherId, publicCode);
        Instant now = clock.instant();
        // The earlier one first: of the invitations of a group at most one may stay not revoked.
        invitations.revokeNotRevoked(group.getId(), now);
        return invitations.save(newInvitation(group.getId(), now));
    }

    /**
     * Revokes the invitation of a group of the teacher. Changes nothing when the invitation is revoked already. Refuses
     * a group of another teacher as a missing one and writes the attempt to the event log.
     */
    @Transactional
    void revokeInvitation(Long teacherId, String publicCode) {
        StudyGroup group = lockOwn(teacherId, publicCode);
        invitations.revokeNotRevoked(group.getId(), clock.instant());
    }

    // The number first, the row under the lock: an object read before the lock would keep its earlier data.
    private StudyGroup lockOwn(Long teacherId, String publicCode) {
        Long id = groups.findIdByPublicCodeAndTeacherUserId(publicCode, teacherId)
                .orElseThrow(() -> notOwn(teacherId, publicCode));
        // Empty only when the group is removed in the meantime, together with the account of its teacher.
        return groups.lockById(id).orElseThrow(() -> notOwn(teacherId, publicCode));
    }

    // The answer of a group that does not exist: it tells nobody whether another teacher has such a group.
    private RefusalException notOwn(Long teacherId, String publicCode) {
        if (groups.existsByPublicCode(publicCode)) {
            EVENTS.refusal(GROUP_ACCESS, ErrorCode.FORBIDDEN, teacherId);
        }
        return new RefusalException(ErrorCode.NOT_FOUND);
    }

    private Invitation newInvitation(Long groupId, Instant now) {
        String code = randomCodes.free(randomCodes::invitationCode, invitations::existsByCode);
        return new Invitation(groupId, code, now.plus(settings.invitationLifetime()));
    }
}
