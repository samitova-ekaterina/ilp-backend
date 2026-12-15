package io.github.samitovaekaterina.ilp.groups.service;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.groups.model.Invitation;
import io.github.samitovaekaterina.ilp.groups.model.StudyGroup;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.users.service.DisplayName;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** What a teacher does with the own groups: the rules of forms, the order of steps and the event log. */
@Service
public class TeacherGroups {

    static final String GROUP_CREATE = "group-create";

    static final String NAME = "name";

    static final String STUDY_LANGUAGE = "studyLanguage";

    // The names of the reasons are the ones the check of a form gives: the front end has one text for each.
    static final String NOT_BLANK = "not-blank";
    static final String UNKNOWN = "unknown";

    private static final EventLog EVENTS = EventLog.of(TeacherGroups.class);

    private final StudyGroups studyGroups;

    private final LearningLinks learningLinks;

    private final LanguageService languageService;

    public TeacherGroups(StudyGroups studyGroups, LearningLinks learningLinks, LanguageService languageService) {
        this.studyGroups = studyGroups;
        this.learningLinks = learningLinks;
        this.languageService = languageService;
    }

    /**
     * Creates a group of the teacher with its first invitation. Refuses with every fault of the form in one answer.
     * Requires the name of the teacher while the account has none, and saves a name sent. The creation is written to
     * the event log. Refuses a session whose sign-in data the account no longer has and writes the refusal to the event
     * log.
     */
    public OwnGroup create(
            Long teacherId, RequestSession session, String name, String studyLanguage, String displayName) {
        List<Violation> faults = new ArrayList<>();
        String groupName = DisplayName.checked(NAME, name, faults);
        Long languageId = languageOf(studyLanguage, faults);
        String teacherName =
                displayName == null ? null : DisplayName.checked(StudyGroups.DISPLAY_NAME, displayName, faults);
        GroupAndInvitation created = studyGroups.create(
                teacherId, session.signInMark(), new NewGroup(groupName, languageId, teacherName), faults);
        // After the operation: a group that was not saved does not get into the log.
        EVENTS.event(GROUP_CREATE, teacherId);
        // A new group has no members yet, so there is nothing to read.
        return ownGroup(created, List.of());
    }

    // All the reads of the answer see one snapshot: a change saved between them cannot mix before and after.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<OwnGroupInList> ownGroups(Long teacherId) {
        List<StudyGroup> groups = studyGroups.ownGroups(teacherId);
        Map<Long, Long> counts = learningLinks.memberCounts(
                groups.stream().map(StudyGroup::getId).toList());
        Map<Long, String> languageCodes = languageService.findCodesByIds(
                groups.stream().map(StudyGroup::getStudyLanguageId).distinct().toList());
        return groups.stream()
                .map(group -> new OwnGroupInList(
                        group.getPublicCode(),
                        group.getName(),
                        languageCodes.get(group.getStudyLanguageId()),
                        counts.get(group.getId())))
                .toList();
    }

    /**
     * Gives a group of the teacher with its invitation and members. Refuses a group of another teacher as a missing one
     * and writes the attempt to the event log.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OwnGroup ownGroup(Long teacherId, String publicCode) {
        // One snapshot, as for the list of groups: the members are read as they were when the group was read.
        GroupAndInvitation found = studyGroups.ownGroup(teacherId, publicCode);
        return ownGroup(found, learningLinks.membersOf(found.group().getId()));
    }

    /**
     * Removes a learner from a group of the teacher. Refuses a learner who is not in the group as an address that does
     * not exist. When it was the last group of the teacher in this language for that learner, the learning link ends.
     * Refuses a group of another teacher as a missing one and writes the attempt to the event log.
     */
    public void removeMember(Long teacherId, String publicCode, String memberId) {
        learningLinks.remove(studyGroups.ownGroupId(teacherId, publicCode), memberId);
    }

    /**
     * Gives a group of the teacher a new name. Refuses a name that breaks the rule of names. Refuses a group of another
     * teacher as a missing one and writes the attempt to the event log.
     */
    public void rename(Long teacherId, String publicCode, String name) {
        List<Violation> faults = new ArrayList<>();
        String kept = DisplayName.checked(NAME, name, faults);
        if (!faults.isEmpty()) {
            throw new InvalidInputException(faults);
        }
        studyGroups.rename(teacherId, publicCode, kept);
    }

    /**
     * Gives a group of the teacher a new invitation. Revokes the invitation that is not revoked yet, in the same
     * operation. Refuses a group of another teacher as a missing one and writes the attempt to the event log.
     */
    public CurrentInvitation renewInvitation(Long teacherId, String publicCode) {
        return current(studyGroups.renewInvitation(teacherId, publicCode));
    }

    /**
     * Revokes the invitation of a group of the teacher. Changes nothing when the invitation is revoked already. Refuses
     * a group of another teacher as a missing one and writes the attempt to the event log.
     */
    public void revokeInvitation(Long teacherId, String publicCode) {
        studyGroups.revokeInvitation(teacherId, publicCode);
    }

    private Long languageOf(String code, List<Violation> faults) {
        if (code == null || code.isBlank()) {
            faults.add(new Violation(STUDY_LANGUAGE, NOT_BLANK));
            return null;
        }
        Optional<Long> id = languageService.findIdByCode(code);
        if (id.isEmpty()) {
            faults.add(new Violation(STUDY_LANGUAGE, UNKNOWN));
        }
        return id.orElse(null);
    }

    private String languageCodeOf(StudyGroup group) {
        return languageService.findCodeById(group.getStudyLanguageId()).orElseThrow();
    }

    private OwnGroup ownGroup(GroupAndInvitation found, List<Member> members) {
        StudyGroup group = found.group();
        return new OwnGroup(
                group.getPublicCode(),
                group.getName(),
                languageCodeOf(group),
                group.getCreatedAt(),
                found.invitation() == null ? null : current(found.invitation()),
                members);
    }

    private static CurrentInvitation current(Invitation invitation) {
        return new CurrentInvitation(invitation.getCode(), invitation.getValidUntil());
    }
}
