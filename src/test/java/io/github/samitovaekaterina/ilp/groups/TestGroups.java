package io.github.samitovaekaterina.ilp.groups;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.groups.model.Course;
import io.github.samitovaekaterina.ilp.groups.model.GroupMembership;
import io.github.samitovaekaterina.ilp.groups.model.Invitation;
import io.github.samitovaekaterina.ilp.groups.model.LearningLink;
import io.github.samitovaekaterina.ilp.groups.model.LearningLinkBreak;
import io.github.samitovaekaterina.ilp.groups.model.LinkKind;
import io.github.samitovaekaterina.ilp.groups.model.StudyGroup;
import io.github.samitovaekaterina.ilp.groups.repository.CourseRepository;
import io.github.samitovaekaterina.ilp.groups.repository.GroupMembershipRepository;
import io.github.samitovaekaterina.ilp.groups.repository.InvitationRepository;
import io.github.samitovaekaterina.ilp.groups.repository.LearningLinkBreakRepository;
import io.github.samitovaekaterina.ilp.groups.repository.LearningLinkRepository;
import io.github.samitovaekaterina.ilp.groups.repository.MemberCount;
import io.github.samitovaekaterina.ilp.groups.repository.StudyGroupRepository;
import io.github.samitovaekaterina.ilp.groups.service.GroupJoining;
import io.github.samitovaekaterina.ilp.groups.service.GroupSettings;
import io.github.samitovaekaterina.ilp.groups.service.LearningLinks;
import io.github.samitovaekaterina.ilp.groups.service.StudyGroups;
import io.github.samitovaekaterina.ilp.groups.service.TeacherGroups;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;
import java.util.stream.Stream;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

/** The groups on stand-ins held in memory, with the accounts of the registration tests: for fast tests of the rules. */
public final class TestGroups {

    /** The first value the stand-in of the random source gives for a group. */
    public static final String FIRST_PUBLIC_CODE = "23456789AB";

    /** The code the source gives right after the first value of a group. */
    public static final String FIRST_INVITATION_CODE = "CDEFGHJK";

    /** The code the source gives right after the first code of an invitation. */
    public static final String NEXT_INVITATION_CODE = "MNPQRSTU";

    /** The language of the groups that existed before a test; the registration tests know it as en. */
    public static final long ID_OF_ENGLISH = 1;

    public static final Duration INVITATION_LIFETIME = Duration.ofDays(14);

    // The links that existed before a test began a year before it.
    private static final Instant NOW_OF_A_LINK = TestRegistration.NOW.minus(Duration.ofDays(365));

    private static final Comparator<GroupMembership> BY_JOINING =
            Comparator.comparing(GroupMembership::getJoinedAt).thenComparing(GroupMembership::getId);

    public final TestRegistration registration = new TestRegistration();

    public final TestClock clock = new TestClock(TestRegistration.NOW);

    public final List<StudyGroup> savedGroups = new ArrayList<>();

    public final List<Invitation> savedInvitations = new ArrayList<>();

    /** The numbers of the groups whose rows were locked, in the order of the locks. */
    public final List<Long> lockedGroups = new ArrayList<>();

    public final List<LearningLink> savedLinks = new ArrayList<>();

    public final List<GroupMembership> savedMemberships = new ArrayList<>();

    public final List<LearningLinkBreak> savedBreaks = new ArrayList<>();

    /** The courses given to the database, also those of an operation that failed: these are never taken back. */
    public final List<Course> savedCourses = new ArrayList<>();

    /** The numbers of the learning links whose rows were locked, in the order of the locks. */
    public final List<Long> lockedLinks = new ArrayList<>();

    /** The locks of groups and links together, in their order: "group 1", "link 2". */
    public final List<String> locksInOrder = new ArrayList<>();

    /** What takes back each link the operation has written; a failed operation of another module calls it. */
    public final List<Runnable> takingBack = new ArrayList<>();

    /** Set by a test: the group is gone when its row is to be locked, as when the account of its teacher is removed. */
    public boolean theGroupIsGoneAtTheLock;

    /** Set by a test: so many savings of an own link are refused because another request opens the course first. */
    public int otherRequestsOpenTheOwnCourse;

    private long lastGroupId;

    private long lastInvitationId;

    private long lastLinkId;

    private long lastMembershipId;

    private long lastBreakId;

    // Gives 0, 1, 2 and so on, so the codes follow the alphabet from its start.
    private final RandomGenerator source = new RandomGenerator() {

        private int next;

        @Override
        public int nextInt(int bound) {
            return next++ % bound;
        }

        @Override
        public long nextLong() {
            throw new AssertionError("A character of a code is chosen with nextInt(bound)");
        }
    };

    public TeacherGroups teacherGroups() {
        return new TeacherGroups(studyGroups(), learningLinks(), registration.languages());
    }

    public GroupJoining groupJoining() {
        return new GroupJoining(
                learningLinks(), registration.invitationCodeAttempts(clock), registration.learning(clock));
    }

    public LearningLinks learningLinks() {
        return new LearningLinks(
                new Groups(),
                new Invitations(),
                new Links(),
                new Memberships(),
                new Breaks(),
                new Courses(),
                registration.accounts(clock),
                registration.learning(clock),
                registration.languages(),
                new RandomCodes(source),
                clock);
    }

    public StudyGroups studyGroups() {
        return new StudyGroups(
                new Groups(),
                new Invitations(),
                registration.accounts(clock),
                new RandomCodes(source),
                new GroupSettings(INVITATION_LIFETIME),
                clock);
    }

    /** A group that existed before the test, without an invitation. */
    public StudyGroup groupOf(long teacherId, String publicCode, String name, Instant createdAt) {
        StudyGroup group = new StudyGroup(name, teacherId, ID_OF_ENGLISH, publicCode, createdAt);
        ReflectionTestUtils.setField(group, "id", ++lastGroupId);
        savedGroups.add(group);
        return group;
    }

    /** An invitation that existed before the test, not revoked. */
    public Invitation invitationOf(StudyGroup group, String code, Instant validUntil) {
        Invitation invitation = new Invitation(group.getId(), code, validUntil);
        ReflectionTestUtils.setField(invitation, "id", ++lastInvitationId);
        savedInvitations.add(invitation);
        return invitation;
    }

    /** A learning link of the learner with the teacher in English that existed before the test; open without an end. */
    public LearningLink linkOf(long learnerId, long teacherId, String publicCode, Instant endedAt) {
        LearningLink link = LearningLink.withTeacher(learnerId, teacherId, ID_OF_ENGLISH, publicCode, NOW_OF_A_LINK);
        ReflectionTestUtils.setField(link, "id", ++lastLinkId);
        ReflectionTestUtils.setField(link, "endedAt", endedAt);
        savedLinks.add(link);
        return link;
    }

    /** A link with an own course that existed before the test: no teacher, in Russian, open. */
    public LearningLink selfDirectedLinkOf(long learnerId, String publicCode) {
        return selfDirectedLinkOf(learnerId, TestRegistration.ID_OF_RUSSIAN, publicCode, null);
    }

    /** The same in the given language; open without an end. Its course has the number 1000. */
    public LearningLink selfDirectedLinkOf(long learnerId, long languageId, String publicCode, Instant endedAt) {
        LearningLink link = LearningLink.withOwnCourse(learnerId, 1000L, languageId, publicCode, NOW_OF_A_LINK);
        ReflectionTestUtils.setField(link, "id", ++lastLinkId);
        ReflectionTestUtils.setField(link, "endedAt", endedAt);
        savedLinks.add(link);
        return link;
    }

    /** A membership of the link in the group that existed before the test and has not ended. */
    public GroupMembership membershipOf(LearningLink link, StudyGroup group) {
        return membershipOf(link, group, NOW_OF_A_LINK);
    }

    /** The same, with the moment of joining. */
    public GroupMembership membershipOf(LearningLink link, StudyGroup group, Instant joinedAt) {
        GroupMembership membership = new GroupMembership(link.getId(), group.getId(), joinedAt);
        ReflectionTestUtils.setField(membership, "id", ++lastMembershipId);
        savedMemberships.add(membership);
        return membership;
    }

    public List<GroupMembership> membershipsOf(LearningLink link) {
        return savedMemberships.stream()
                .filter(membership -> membership.getLearningLinkId().equals(link.getId()))
                .toList();
    }

    public List<Invitation> notRevokedOf(StudyGroup group) {
        return savedInvitations.stream()
                .filter(invitation ->
                        invitation.getStudyGroupId().equals(group.getId()) && invitation.getRevokedAt() == null)
                .toList();
    }

    private Optional<StudyGroup> savedGroup(Long id) {
        return savedGroups.stream().filter(group -> group.getId().equals(id)).findFirst();
    }

    private final class Groups implements StudyGroupRepository {

        @Override
        public StudyGroup save(StudyGroup group) {
            // What the database does with a second group of the same short value.
            if (existsByPublicCode(group.getPublicCode())) {
                throw new DataIntegrityViolationException("uq_study_group__public_code");
            }
            // The database gives the number of the row when it saves; here the stand-in does.
            ReflectionTestUtils.setField(group, "id", ++lastGroupId);
            savedGroups.add(group);
            return group;
        }

        @Override
        public boolean existsByPublicCode(String publicCode) {
            return savedGroups.stream().anyMatch(group -> group.getPublicCode().equals(publicCode));
        }

        @Override
        public Optional<StudyGroup> findById(Long id) {
            return savedGroup(id);
        }

        @Override
        public Optional<StudyGroup> findByPublicCode(String publicCode) {
            return savedGroups.stream()
                    .filter(group -> group.getPublicCode().equals(publicCode))
                    .findFirst();
        }

        @Override
        public List<StudyGroup> findByIdIn(Collection<Long> ids) {
            return savedGroups.stream()
                    .filter(group -> ids.contains(group.getId()))
                    .toList();
        }

        @Override
        public Optional<StudyGroup> findByPublicCodeAndTeacherUserId(String publicCode, Long teacherUserId) {
            return savedGroups.stream()
                    .filter(group -> group.getPublicCode().equals(publicCode)
                            && group.getTeacherUserId().equals(teacherUserId))
                    .findFirst();
        }

        @Override
        public List<StudyGroup> findByTeacherUserIdOrderByCreatedAtAscIdAsc(Long teacherUserId) {
            return savedGroups.stream()
                    .filter(group -> group.getTeacherUserId().equals(teacherUserId))
                    .sorted(Comparator.comparing(StudyGroup::getCreatedAt).thenComparing(StudyGroup::getId))
                    .toList();
        }

        @Override
        public Optional<Long> findIdByPublicCodeAndTeacherUserId(String publicCode, Long teacherUserId) {
            return findByPublicCodeAndTeacherUserId(publicCode, teacherUserId).map(StudyGroup::getId);
        }

        // A stand-in has no rows to lock: it remembers that the lock was asked for.
        @Override
        public Optional<StudyGroup> lockById(Long id) {
            lockedGroups.add(id);
            locksInOrder.add("group " + id);
            if (theGroupIsGoneAtTheLock) {
                savedGroups.removeIf(group -> group.getId().equals(id));
            }
            return savedGroup(id);
        }
    }

    private final class Invitations implements InvitationRepository {

        @Override
        public Invitation save(Invitation invitation) {
            // What the database does: a code is unique, and of the invitations of a group one at most is not revoked.
            if (existsByCode(invitation.getCode())) {
                throw new DataIntegrityViolationException("uq_invitation__code");
            }
            if (findByStudyGroupIdAndRevokedAtIsNull(invitation.getStudyGroupId())
                    .isPresent()) {
                throw new DataIntegrityViolationException("uq_invitation__not_revoked");
            }
            ReflectionTestUtils.setField(invitation, "id", ++lastInvitationId);
            savedInvitations.add(invitation);
            return invitation;
        }

        @Override
        public boolean existsByCode(String code) {
            return savedInvitations.stream()
                    .anyMatch(invitation -> invitation.getCode().equals(code));
        }

        @Override
        public Optional<Invitation> findByStudyGroupIdAndRevokedAtIsNull(Long studyGroupId) {
            return savedInvitations.stream()
                    .filter(invitation ->
                            invitation.getStudyGroupId().equals(studyGroupId) && invitation.getRevokedAt() == null)
                    .findFirst();
        }

        @Override
        public Optional<Invitation> findByCode(String code) {
            return savedInvitations.stream()
                    .filter(invitation -> invitation.getCode().equals(code))
                    .findFirst();
        }

        @Override
        public Optional<Long> findStudyGroupIdByCode(String code) {
            return findByCode(code).map(Invitation::getStudyGroupId);
        }

        @Override
        public void revokeNotRevoked(Long studyGroupId, Instant moment) {
            findByStudyGroupIdAndRevokedAtIsNull(studyGroupId)
                    .ifPresent(invitation -> ReflectionTestUtils.setField(invitation, "revokedAt", moment));
        }
    }

    /** A refusal of the database as the repositories pass it on, with the name of the broken rule. */
    public static DataIntegrityViolationException refusedBy(String constraint) {
        return new DataIntegrityViolationException(
                "refused", new ConstraintViolationException("refused", new SQLException("refused"), constraint));
    }

    private final class Courses implements CourseRepository {

        @Override
        public Course save(Course course) {
            ReflectionTestUtils.setField(course, "id", 500L + savedCourses.size());
            savedCourses.add(course);
            return course;
        }
    }

    private final class Links implements LearningLinkRepository {

        @Override
        public LearningLink save(LearningLink link) {
            if (link.getKind() == LinkKind.SELF_DIRECTED) {
                refuseASecondOpenOwnCourse(link);
            }
            // What the database does: of the links of a learner with a teacher in a language one at most is open.
            boolean anotherIsOpen = savedLinks.stream()
                    .anyMatch(other -> other.getEndedAt() == null
                            && other.getLearnerUserId().equals(link.getLearnerUserId())
                            && link.getTeacherUserId() != null
                            && link.getTeacherUserId().equals(other.getTeacherUserId())
                            && other.getStudyLanguageId().equals(link.getStudyLanguageId()));
            if (anotherIsOpen) {
                throw new DataIntegrityViolationException("uq_learning_link__open_triple");
            }
            ReflectionTestUtils.setField(link, "id", ++lastLinkId);
            savedLinks.add(link);
            takingBack.add(() -> savedLinks.remove(link));
            return link;
        }

        @Override
        public boolean existsByPublicCode(String publicCode) {
            return savedLinks.stream().anyMatch(link -> link.getPublicCode().equals(publicCode));
        }

        @Override
        public List<Long> findIdsLatestFirst(Long learnerId, Long teacherId, Long languageId) {
            return savedLinks.stream()
                    .filter(link -> link.getLearnerUserId().equals(learnerId)
                            && teacherId.equals(link.getTeacherUserId())
                            && link.getStudyLanguageId().equals(languageId))
                    .sorted(Comparator.comparing(
                                    LearningLink::getEndedAt, Comparator.nullsFirst(Comparator.<Instant>reverseOrder()))
                            .thenComparing(LearningLink::getId, Comparator.<Long>reverseOrder()))
                    .map(LearningLink::getId)
                    .toList();
        }

        private void refuseASecondOpenOwnCourse(LearningLink link) {
            if (otherRequestsOpenTheOwnCourse > 0) {
                otherRequestsOpenTheOwnCourse--;
                // The course of the other request is seen only after its last refusal of this one.
                if (otherRequestsOpenTheOwnCourse == 0) {
                    selfDirectedLinkOf(link.getLearnerUserId(), link.getStudyLanguageId(), "TTTTTTTTTT", null);
                }
                throw refusedBy("uq_learning_link__open_self_directed");
            }
        }

        @Override
        public Optional<Long> findIdOfTheOpenOwnCourse(Long learnerId, Long languageId) {
            return savedLinks.stream()
                    .filter(link -> link.getKind() == LinkKind.SELF_DIRECTED
                            && link.getLearnerUserId().equals(learnerId)
                            && link.getStudyLanguageId().equals(languageId)
                            && link.getEndedAt() == null)
                    .map(LearningLink::getCourseId)
                    .findFirst();
        }

        @Override
        public List<LearningLink> findOpenSelfDirected(Long learnerId) {
            return savedLinks.stream()
                    .filter(link -> link.getKind() == LinkKind.SELF_DIRECTED
                            && link.getLearnerUserId().equals(learnerId)
                            && link.getEndedAt() == null)
                    .toList();
        }

        @Override
        public Optional<Long> findIdByPublicCode(String publicCode) {
            return savedLinks.stream()
                    .filter(link -> link.getPublicCode().equals(publicCode))
                    .map(LearningLink::getId)
                    .findFirst();
        }

        @Override
        public List<LearningLink> findByIdIn(Collection<Long> ids) {
            return savedLinks.stream()
                    .filter(link -> ids.contains(link.getId()))
                    .toList();
        }

        @Override
        public List<LearningLink> findByLearnerUserIdAndEndedAtIsNullOrderByStartedAtAscIdAsc(Long learnerUserId) {
            return savedLinks.stream()
                    .filter(link -> link.getLearnerUserId().equals(learnerUserId) && link.getEndedAt() == null)
                    .sorted(Comparator.comparing(LearningLink::getStartedAt).thenComparing(LearningLink::getId))
                    .toList();
        }

        // A stand-in has no rows to lock: it remembers that the lock was asked for.
        @Override
        public Optional<LearningLink> lockById(Long id) {
            lockedLinks.add(id);
            locksInOrder.add("link " + id);
            return Optional.of(savedLink(id));
        }

        private LearningLink savedLink(Long id) {
            return savedLinks.stream()
                    .filter(link -> link.getId().equals(id))
                    .findFirst()
                    .orElseThrow();
        }
    }

    private final class Memberships implements GroupMembershipRepository {

        @Override
        public GroupMembership save(GroupMembership membership) {
            // What the database does: a learning link is in a group once at a time.
            if (existsByLearningLinkIdAndStudyGroupIdAndLeftAtIsNull(
                    membership.getLearningLinkId(), membership.getStudyGroupId())) {
                throw new DataIntegrityViolationException("uq_group_membership__active");
            }
            ReflectionTestUtils.setField(membership, "id", ++lastMembershipId);
            savedMemberships.add(membership);
            return membership;
        }

        @Override
        public boolean existsByLearningLinkIdAndStudyGroupIdAndLeftAtIsNull(Long learningLinkId, Long studyGroupId) {
            return findByLearningLinkIdAndStudyGroupIdAndLeftAtIsNull(learningLinkId, studyGroupId)
                    .isPresent();
        }

        @Override
        public Optional<GroupMembership> findByLearningLinkIdAndStudyGroupIdAndLeftAtIsNull(
                Long learningLinkId, Long studyGroupId) {
            return active().filter(membership -> membership.getLearningLinkId().equals(learningLinkId)
                            && membership.getStudyGroupId().equals(studyGroupId))
                    .findFirst();
        }

        @Override
        public boolean existsByLearningLinkIdAndLeftAtIsNull(Long learningLinkId) {
            return active().anyMatch(
                            membership -> membership.getLearningLinkId().equals(learningLinkId));
        }

        @Override
        public List<GroupMembership> findByStudyGroupIdAndLeftAtIsNullOrderByJoinedAtAscIdAsc(Long studyGroupId) {
            return active().filter(membership -> membership.getStudyGroupId().equals(studyGroupId))
                    .sorted(BY_JOINING)
                    .toList();
        }

        @Override
        public List<GroupMembership> findByLearningLinkIdInAndLeftAtIsNullOrderByJoinedAtAscIdAsc(
                Collection<Long> learningLinkIds) {
            return active().filter(membership -> learningLinkIds.contains(membership.getLearningLinkId()))
                    .sorted(BY_JOINING)
                    .toList();
        }

        @Override
        public List<MemberCount> countMembersOf(Collection<Long> studyGroupIds) {
            return studyGroupIds.stream()
                    .map(id -> new MemberCount(
                            id,
                            active().filter(membership ->
                                            membership.getStudyGroupId().equals(id))
                                    .count()))
                    .filter(count -> count.members() > 0)
                    .toList();
        }

        private Stream<GroupMembership> active() {
            return savedMemberships.stream().filter(membership -> membership.getLeftAt() == null);
        }
    }

    private final class Breaks implements LearningLinkBreakRepository {

        @Override
        public LearningLinkBreak save(LearningLinkBreak linkBreak) {
            // What the database does: a break lasts some time.
            if (!linkBreak.getEndedAt().isAfter(linkBreak.getStartedAt())) {
                throw new DataIntegrityViolationException("ck_learning_link_break__ended_after_started");
            }
            ReflectionTestUtils.setField(linkBreak, "id", ++lastBreakId);
            savedBreaks.add(linkBreak);
            return linkBreak;
        }
    }
}
