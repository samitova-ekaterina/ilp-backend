package io.github.samitovaekaterina.ilp.groups;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.groups.model.Invitation;
import io.github.samitovaekaterina.ilp.groups.model.StudyGroup;
import io.github.samitovaekaterina.ilp.groups.repository.InvitationRepository;
import io.github.samitovaekaterina.ilp.groups.repository.StudyGroupRepository;
import io.github.samitovaekaterina.ilp.groups.service.GroupSettings;
import io.github.samitovaekaterina.ilp.groups.service.StudyGroups;
import io.github.samitovaekaterina.ilp.groups.service.TeacherGroups;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;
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

    public final TestRegistration registration = new TestRegistration();

    public final TestClock clock = new TestClock(TestRegistration.NOW);

    public final List<StudyGroup> savedGroups = new ArrayList<>();

    public final List<Invitation> savedInvitations = new ArrayList<>();

    /** The numbers of the groups whose rows were locked, in the order of the locks. */
    public final List<Long> lockedGroups = new ArrayList<>();

    /** Set by a test: the group is gone when its row is to be locked, as when the account of its teacher is removed. */
    public boolean theGroupIsGoneAtTheLock;

    private long lastGroupId;

    private long lastInvitationId;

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
        return new TeacherGroups(studyGroups(), registration.languages());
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
        public void revokeNotRevoked(Long studyGroupId, Instant moment) {
            findByStudyGroupIdAndRevokedAtIsNull(studyGroupId)
                    .ifPresent(invitation -> ReflectionTestUtils.setField(invitation, "revokedAt", moment));
        }
    }
}
