package io.github.samitovaekaterina.ilp.groups.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.groups.model.GroupMembership;
import io.github.samitovaekaterina.ilp.groups.model.Invitation;
import io.github.samitovaekaterina.ilp.groups.model.LearningLink;
import io.github.samitovaekaterina.ilp.groups.model.LearningLinkBreak;
import io.github.samitovaekaterina.ilp.groups.model.StudyGroup;
import io.github.samitovaekaterina.ilp.groups.repository.GroupMembershipRepository;
import io.github.samitovaekaterina.ilp.groups.repository.InvitationRepository;
import io.github.samitovaekaterina.ilp.groups.repository.LearningLinkBreakRepository;
import io.github.samitovaekaterina.ilp.groups.repository.LearningLinkRepository;
import io.github.samitovaekaterina.ilp.groups.repository.StudyGroupRepository;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.users.service.Accounts;
import io.github.samitovaekaterina.ilp.users.service.DisplayName;
import io.github.samitovaekaterina.ilp.users.service.Learning;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The learning links of the groups and their memberships in the database: the one place that changes a learning link
 * or a membership, always under the locks of their rows. Each method is one operation.
 */
@Service
public class LearningLinks {

    static final String CODE = "code";

    private final StudyGroupRepository groups;

    private final InvitationRepository invitations;

    private final LearningLinkRepository links;

    private final GroupMembershipRepository memberships;

    private final LearningLinkBreakRepository breaks;

    private final Accounts accounts;

    private final Learning learning;

    private final LanguageService languageService;

    private final RandomCodes randomCodes;

    private final Clock clock;

    public LearningLinks(
            StudyGroupRepository groups,
            InvitationRepository invitations,
            LearningLinkRepository links,
            GroupMembershipRepository memberships,
            LearningLinkBreakRepository breaks,
            Accounts accounts,
            Learning learning,
            LanguageService languageService,
            RandomCodes randomCodes,
            Clock clock) {
        this.groups = groups;
        this.invitations = invitations;
        this.links = links;
        this.memberships = memberships;
        this.breaks = breaks;
        this.accounts = accounts;
        this.learning = learning;
        this.languageService = languageService;
        this.randomCodes = randomCodes;
        this.clock = clock;
    }

    /**
     * The code is expected in the stored form. Refuses a code of no invitation, the teacher of the group, a revoked
     * invitation and one whose time has passed; locks nothing and changes nothing.
     */
    @Transactional(readOnly = true)
    InvitationPreview preview(Long personId, String code) {
        Invitation invitation = invitations.findByCode(code).orElseThrow(LearningLinks::unknownCode);
        StudyGroup group = groups.findById(invitation.getStudyGroupId()).orElseThrow(LearningLinks::unknownCode);
        refuseTheTeacher(group, personId);
        refuseWhenItDoesNotWork(invitation, clock.instant());
        return new InvitationPreview(group.getName(), teacherNameOf(group), languageCodeOf(group));
    }

    /**
     * The code is expected in the stored form and a name, when one is sent, checked by the rule of DisplayName; the
     * name is saved to the account, and the person learns from now on. Refuses a code of no invitation, the teacher of
     * the group, a revoked invitation, one whose time has passed and, while the account has no name, a form without
     * one; then nothing is saved. A session whose sign-in data the account no longer has is refused and written to the
     * event log.
     */
    @Transactional
    Membership join(Long learnerId, RequestSession session, String code, String displayName) {
        // The account first: two joinings of one person wait for each other here, and so do their links.
        String nameOfTheAccount = accounts.displayNameAfter(learnerId, session.signInMark(), null);
        Long groupId = invitations.findStudyGroupIdByCode(code).orElseThrow(LearningLinks::unknownCode);
        // Empty only when the group is removed in the meantime, together with the account of its teacher.
        StudyGroup group = groups.lockById(groupId).orElseThrow(LearningLinks::unknownCode);
        Invitation invitation = invitations.findByCode(code).orElseThrow(LearningLinks::unknownCode);
        refuseTheTeacher(group, learnerId);
        LearningLink link = links.findIdsOf(learnerId, group.getTeacherUserId(), group.getStudyLanguageId()).stream()
                .findFirst()
                .flatMap(links::lockById)
                .orElse(null);
        // Read after the waits for the locks, as the moments of all changes are; the checks go by the same moment.
        Instant now = clock.instant();
        refuseWhenItDoesNotWork(invitation, now);
        // The account changes only after every check: a refused joining leaves it as it was.
        if (displayName != null) {
            accounts.displayNameAfter(learnerId, session.signInMark(), displayName);
        } else if (nameOfTheAccount == null) {
            throw new InvalidInputException(List.of(DisplayName.missing(StudyGroups.DISPLAY_NAME)));
        }
        SignedInUser newLearner = learning.begin(learnerId, session).orElse(null);
        if (link == null) {
            String publicCode = randomCodes.free(randomCodes::publicCode, links::existsByPublicCode);
            link = links.save(LearningLink.withTeacher(
                    learnerId, group.getTeacherUserId(), group.getStudyLanguageId(), publicCode, now));
        } else if (link.getEndedAt() != null) {
            Instant endedAt = link.getEndedAt();
            link.goOn();
            // A link that ended at this very moment goes on without a break.
            if (endedAt.isBefore(now)) {
                breaks.save(new LearningLinkBreak(link.getId(), endedAt, now));
            }
        }
        boolean created =
                !memberships.existsByLearningLinkIdAndStudyGroupIdAndLeftAtIsNull(link.getId(), group.getId());
        if (created) {
            memberships.save(new GroupMembership(link.getId(), group.getId(), now));
        }
        return new Membership(
                group.getPublicCode(),
                group.getName(),
                teacherNameOf(group),
                link.getPublicCode(),
                created,
                newLearner);
    }

    /**
     * The person is not in the group, or there is no such group: answered as an address that does not exist. When the
     * last membership of the learning link ends, the link ends at the same moment.
     */
    @Transactional
    public void leave(Long learnerId, String groupCode) {
        StudyGroup group = groups.findByPublicCode(groupCode).orElseThrow(LearningLinks::notFound);
        Long linkId = links.findIdsOf(learnerId, group.getTeacherUserId(), group.getStudyLanguageId()).stream()
                .findFirst()
                .orElseThrow(LearningLinks::notFound);
        endMembership(group.getId(), linkId);
    }

    /**
     * The group is expected checked to be the teacher's own. A link that is not in the group is answered as an address
     * that does not exist. When the last membership of the learning link ends, the link ends at the same moment.
     */
    @Transactional
    void remove(Long groupId, String linkCode) {
        Long linkId = links.findIdByPublicCode(linkCode).orElseThrow(LearningLinks::notFound);
        endMembership(groupId, linkId);
    }

    /** The open learning links of the learner, the oldest first, each with the groups it is in now. */
    @Transactional(readOnly = true)
    public List<OwnLink> ownLinks(Long learnerId) {
        List<LearningLink> open = links.findByLearnerUserIdAndEndedAtIsNullOrderByStartedAtAscIdAsc(learnerId);
        Map<Long, List<GroupMembership>> membershipsOfLinks = memberships
                .findByLearningLinkIdInAndLeftAtIsNullOrderByJoinedAtAscIdAsc(
                        open.stream().map(LearningLink::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(GroupMembership::getLearningLinkId));
        Map<Long, StudyGroup> groupsOfLinks = groups
                .findByIdIn(membershipsOfLinks.values().stream()
                        .flatMap(List::stream)
                        .map(GroupMembership::getStudyGroupId)
                        .toList())
                .stream()
                .collect(Collectors.toMap(StudyGroup::getId, group -> group));
        Map<Long, String> teacherNames = accounts.displayNamesOf(open.stream()
                .map(LearningLink::getTeacherUserId)
                .filter(Objects::nonNull)
                .toList());
        return open.stream()
                .map(link -> new OwnLink(
                        link.getPublicCode(),
                        link.getKind().getWord(),
                        languageService.findCodeById(link.getStudyLanguageId()).orElseThrow(),
                        teacherNames.get(link.getTeacherUserId()),
                        link.getStartedAt(),
                        membershipsOfLinks.getOrDefault(link.getId(), List.of()).stream()
                                .map(membership -> groupsOfLinks.get(membership.getStudyGroupId()))
                                .map(group -> new LinkGroup(group.getPublicCode(), group.getName()))
                                .toList()))
                .toList();
    }

    /** The learners in the group now, by the time they joined; the group is expected checked. */
    @Transactional(readOnly = true)
    List<Member> membersOf(Long groupId) {
        List<GroupMembership> active = memberships.findByStudyGroupIdAndLeftAtIsNullOrderByJoinedAtAscIdAsc(groupId);
        Map<Long, LearningLink> linksOfMembers =
                links
                        .findByIdIn(active.stream()
                                .map(GroupMembership::getLearningLinkId)
                                .toList())
                        .stream()
                        .collect(Collectors.toMap(LearningLink::getId, link -> link));
        Map<Long, String> names = accounts.displayNamesOf(linksOfMembers.values().stream()
                .map(LearningLink::getLearnerUserId)
                .toList());
        return active.stream()
                .map(membership -> {
                    LearningLink link = linksOfMembers.get(membership.getLearningLinkId());
                    return new Member(
                            link.getPublicCode(), names.get(link.getLearnerUserId()), membership.getJoinedAt());
                })
                .toList();
    }

    /** How many learners each group has now; a group without them stands with 0. */
    @Transactional(readOnly = true)
    Map<Long, Long> memberCounts(Collection<Long> groupIds) {
        Map<Long, Long> counts = new HashMap<>();
        groupIds.forEach(id -> counts.put(id, 0L));
        memberships.countMembersOf(groupIds).forEach(count -> counts.put(count.studyGroupId(), count.members()));
        return counts;
    }

    // The group first, the link second, as in every operation that changes both; the moment after the locks.
    private void endMembership(Long groupId, Long linkId) {
        StudyGroup group = groups.lockById(groupId).orElseThrow(LearningLinks::notFound);
        LearningLink link = links.lockById(linkId).orElseThrow(LearningLinks::notFound);
        Instant now = clock.instant();
        GroupMembership membership = memberships
                .findByLearningLinkIdAndStudyGroupIdAndLeftAtIsNull(link.getId(), group.getId())
                .orElseThrow(LearningLinks::notFound);
        membership.leave(now);
        // The query sees the membership just ended: the changes are written to the database before it runs.
        if (!memberships.existsByLearningLinkIdAndLeftAtIsNull(link.getId())) {
            link.end(now);
        }
    }

    private String teacherNameOf(StudyGroup group) {
        return accounts.displayNamesOf(List.of(group.getTeacherUserId())).get(group.getTeacherUserId());
    }

    private String languageCodeOf(StudyGroup group) {
        return languageService.findCodeById(group.getStudyLanguageId()).orElseThrow();
    }

    private static void refuseTheTeacher(StudyGroup group, Long personId) {
        if (group.getTeacherUserId().equals(personId)) {
            throw new RefusalException(ErrorCode.OWN_GROUP);
        }
    }

    // Revoked comes first: an invitation that is revoked and past its time as well is answered as revoked.
    private static void refuseWhenItDoesNotWork(Invitation invitation, Instant now) {
        if (invitation.getRevokedAt() != null) {
            throw new RefusalException(ErrorCode.INVITATION_REVOKED);
        }
        if (!now.isBefore(invitation.getValidUntil())) {
            throw new RefusalException(ErrorCode.INVITATION_EXPIRED);
        }
    }

    // The code of no invitation is a fault of the form, as a code of the wrong form is.
    private static InvalidInputException unknownCode() {
        return new InvalidInputException(List.of(new Violation(CODE, TeacherGroups.UNKNOWN)));
    }

    private static RefusalException notFound() {
        return new RefusalException(ErrorCode.NOT_FOUND);
    }
}
