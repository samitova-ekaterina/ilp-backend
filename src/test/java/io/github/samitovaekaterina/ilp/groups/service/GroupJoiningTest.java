package io.github.samitovaekaterina.ilp.groups.service;

import static io.github.samitovaekaterina.ilp.groups.TestGroups.FIRST_PUBLIC_CODE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.groups.TestGroups;
import io.github.samitovaekaterina.ilp.groups.model.DecisionMode;
import io.github.samitovaekaterina.ilp.groups.model.GroupMembership;
import io.github.samitovaekaterina.ilp.groups.model.Invitation;
import io.github.samitovaekaterina.ilp.groups.model.LearningLink;
import io.github.samitovaekaterina.ilp.groups.model.LinkKind;
import io.github.samitovaekaterina.ilp.groups.model.StudyGroup;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.FailedAttempt;
import io.github.samitovaekaterina.ilp.users.service.Learning;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.util.ReflectionTestUtils;

class GroupJoiningTest {

    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;

    private static final long BORIS = TestRegistration.ID_OF_ANOTHER_ACCOUNT;

    private static final String EMAIL = "anna@example.com";

    private static final Instant NOW = TestRegistration.NOW;

    private static final String CODE = "KKKKKKKK";

    private static final String GROUP = "BBBBBBBBBB";

    private static final String ONE_MORE_LINK = "EEEEEEEEEE";

    private final TestGroups groups = new TestGroups();

    private final GroupJoining groupJoining = groups.groupJoining();

    private final AppUser anna = groups.registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    private final AppUser boris = groups.registration.anotherAccount("boris@example.com");

    private final RequestSession sessionOfAnna = groups.registration.signedIn(ANNA);

    private final SignedInUser learnerAnna = new SignedInUser(ANNA, EMAIL, Set.of(Role.LEARNER));

    private final StudyGroup group = groups.groupOf(BORIS, GROUP, "Tuesday evening", NOW.minus(Duration.ofDays(30)));

    private final Invitation invitation = groups.invitationOf(group, CODE, NOW.plus(Duration.ofDays(3)));

    @BeforeEach
    void bothHaveNames() {
        anna.changeDisplayName("Anna");
        boris.changeDisplayName("Boris");
    }

    @Test
    void aPersonSeesTheGroupItsTeacherAndItsLanguageBeforeJoiningAndNothingIsLockedOrSaved() {
        InvitationPreview preview = groupJoining.preview(learnerAnna, " kkkk-kkkk ");

        assertThat(preview).isEqualTo(new InvitationPreview("Tuesday evening", "Boris", "en"));
        assertThat(groups.savedLinks).isEmpty();
        assertThat(groups.savedMemberships).isEmpty();
        assertThat(groups.lockedGroups).isEmpty();
        assertThat(groups.registration.lockedUsers).isEmpty();
    }

    @Test
    void aPersonJoinsWithANewLearningLinkAndAMembershipFromTheMomentReadAfterTheLocks() {
        List<String> locksAtEachReading = new ArrayList<>();
        groups.clock.onEachReading(() -> locksAtEachReading.add(locks()));

        Membership membership = groupJoining.join(learnerAnna, sessionOfAnna, CODE, null);

        assertThat(membership)
                .isEqualTo(new Membership(GROUP, "Tuesday evening", "Boris", FIRST_PUBLIC_CODE, true, null));
        LearningLink link = groups.savedLinks.getFirst();
        assertThat(groups.savedLinks).containsExactly(link);
        assertThat(link.getKind()).isEqualTo(LinkKind.WITH_TEACHER);
        assertThat(link.getLearnerUserId()).isEqualTo(ANNA);
        assertThat(link.getTeacherUserId()).isEqualTo(BORIS);
        assertThat(link.getStudyLanguageId()).isEqualTo(TestGroups.ID_OF_ENGLISH);
        assertThat(link.getStartedAt()).isEqualTo(NOW);
        assertThat(link.getEndedAt()).isNull();
        assertThat(link.getPublicCode()).isEqualTo(FIRST_PUBLIC_CODE);
        assertThat(List.of(link.getLevelDecisionMode(), link.getAdaptationDecisionMode(), link.getQueueDecisionMode()))
                .containsOnly(DecisionMode.SELF);
        GroupMembership saved = groups.savedMemberships.getFirst();
        assertThat(groups.savedMemberships).containsExactly(saved);
        assertThat(saved.getLearningLinkId()).isEqualTo(link.getId());
        assertThat(saved.getStudyGroupId()).isEqualTo(group.getId());
        assertThat(saved.getJoinedAt()).isEqualTo(NOW);
        assertThat(saved.getLeftAt()).isNull();
        // The count of the code reads the clock before anything is locked, the joining after the account and the group.
        assertThat(locksAtEachReading).containsExactly("account 0, group 0, link 0", "account 1, group 1, link 0");
    }

    @Test
    void aPersonInTheGroupAlreadyIsAnsweredWithTheSameMembershipAndNothingIsAdded() {
        groupJoining.join(learnerAnna, sessionOfAnna, CODE, null);

        Membership again = groupJoining.join(learnerAnna, sessionOfAnna, CODE, null);

        assertThat(again).isEqualTo(new Membership(GROUP, "Tuesday evening", "Boris", FIRST_PUBLIC_CODE, false, null));
        assertThat(groups.savedLinks).hasSize(1);
        assertThat(groups.savedMemberships).hasSize(1);
        assertThat(groups.lockedLinks)
                .containsExactly(groups.savedLinks.getFirst().getId());
    }

    @Test
    void aSecondGroupOfTheSameTeacherInTheSameLanguageAddsAMembershipToTheSameLink() {
        StudyGroup second = groups.groupOf(BORIS, "CCCCCCCCCC", "Thursday morning", NOW.minus(Duration.ofDays(2)));
        groups.invitationOf(second, "MMMMMMMM", NOW.plus(Duration.ofDays(3)));
        groupJoining.join(learnerAnna, sessionOfAnna, CODE, null);

        Membership toTheSecond = groupJoining.join(learnerAnna, sessionOfAnna, "MMMMMMMM", null);

        assertThat(toTheSecond)
                .isEqualTo(new Membership("CCCCCCCCCC", "Thursday morning", "Boris", FIRST_PUBLIC_CODE, true, null));
        LearningLink link = groups.savedLinks.getFirst();
        assertThat(groups.savedLinks).containsExactly(link);
        assertThat(groups.membershipsOf(link))
                .extracting(GroupMembership::getStudyGroupId)
                .containsExactly(group.getId(), second.getId());
    }

    @Test
    void anOpenLinkWithTheTeacherGetsTheMembershipAndGoesOnWithoutABreak() {
        LearningLink open = groups.linkOf(ANNA, BORIS, ONE_MORE_LINK, null);

        Membership membership = groupJoining.join(learnerAnna, sessionOfAnna, CODE, null);

        assertThat(membership.learningLinkId()).isEqualTo(ONE_MORE_LINK);
        assertThat(groups.savedLinks).containsExactly(open);
        assertThat(groups.membershipsOf(open)).hasSize(1);
        assertThat(groups.savedBreaks).isEmpty();
    }

    @Test
    void aLinkThatHasEndedGoesOnAndTheTimeAwayIsKeptAsABreak() {
        Instant ended = NOW.minus(Duration.ofDays(40));
        LearningLink earlier = groups.linkOf(ANNA, BORIS, ONE_MORE_LINK, ended);
        ReflectionTestUtils.setField(earlier, "accessUntil", LocalDate.of(2027, 1, 10));
        List<String> locksAtEachReading = new ArrayList<>();
        groups.clock.onEachReading(() -> locksAtEachReading.add(locks()));

        Membership membership = groupJoining.join(learnerAnna, sessionOfAnna, CODE, null);

        assertThat(membership.learningLinkId()).isEqualTo(ONE_MORE_LINK);
        assertThat(groups.savedLinks).containsExactly(earlier);
        assertThat(earlier.getEndedAt()).isNull();
        assertThat(earlier.getAccessUntil()).isNull();
        assertThat(groups.savedBreaks).singleElement().satisfies(linkBreak -> {
            assertThat(linkBreak.getLearningLinkId()).isEqualTo(earlier.getId());
            assertThat(linkBreak.getStartedAt()).isEqualTo(ended);
            assertThat(linkBreak.getEndedAt()).isEqualTo(NOW);
        });
        assertThat(groups.membershipsOf(earlier)).hasSize(1);
        assertThat(groups.lockedLinks).containsExactly(earlier.getId());
        assertThat(locksAtEachReading).containsExactly("account 0, group 0, link 0", "account 1, group 1, link 1");
    }

    @Test
    void aLinkThatEndedAtThisVeryMomentGoesOnWithoutABreak() {
        LearningLink earlier = groups.linkOf(ANNA, BORIS, ONE_MORE_LINK, NOW);

        groupJoining.join(learnerAnna, sessionOfAnna, CODE, null);

        assertThat(earlier.getEndedAt()).isNull();
        assertThat(groups.savedBreaks).isEmpty();
    }

    @Test
    void theTeacherOfTheGroupIsRefusedAndNeitherLearnsNorChangesTheName() {
        SignedInUser teacherBoris = new SignedInUser(BORIS, "boris@example.com", Set.of(Role.TEACHER));
        RequestSession sessionOfBoris = groups.registration.signedIn(BORIS);
        ReflectionTestUtils.setField(boris, "learns", false);

        assertRefused(() -> groupJoining.preview(teacherBoris, CODE), ErrorCode.OWN_GROUP);
        assertRefused(() -> groupJoining.join(teacherBoris, sessionOfBoris, CODE, "Boris B."), ErrorCode.OWN_GROUP);

        assertThat(boris.isLearns()).isFalse();
        assertThat(boris.getDisplayName()).isEqualTo("Boris");
        assertNothingIsSaved();
    }

    @Test
    void aRevokedInvitationIsAnsweredAsRevokedAlsoWhenItsTimeHasPassed() {
        ReflectionTestUtils.setField(invitation, "revokedAt", NOW.minus(Duration.ofDays(1)));
        ReflectionTestUtils.setField(invitation, "validUntil", NOW.minus(Duration.ofHours(1)));

        assertRefused(() -> groupJoining.preview(learnerAnna, CODE), ErrorCode.INVITATION_REVOKED);
        assertRefused(() -> groupJoining.join(learnerAnna, sessionOfAnna, CODE, null), ErrorCode.INVITATION_REVOKED);

        assertNothingIsSaved();
    }

    @Test
    void anInvitationWorksUntilTheMomentBeforeTheEndOfItsTime() {
        ReflectionTestUtils.setField(invitation, "validUntil", NOW.plusSeconds(1));

        assertThat(groupJoining.preview(learnerAnna, CODE).groupName()).isEqualTo("Tuesday evening");

        groups.clock.advance(Duration.ofSeconds(1));
        assertRefused(() -> groupJoining.preview(learnerAnna, CODE), ErrorCode.INVITATION_EXPIRED);
        assertRefused(() -> groupJoining.join(learnerAnna, sessionOfAnna, CODE, null), ErrorCode.INVITATION_EXPIRED);
        assertNothingIsSaved();
    }

    @Test
    void aCodeOfNoInvitationIsUnknownAndAnEmptyOneIsNotFilledIn() {
        assertInvalid(() -> groupJoining.preview(learnerAnna, "NNNNNNNN"), new Violation("code", "unknown"));
        assertInvalid(() -> groupJoining.preview(learnerAnna, null), new Violation("code", "not-blank"));
        assertInvalid(
                () -> groupJoining.join(learnerAnna, sessionOfAnna, " - ", null), new Violation("code", "not-blank"));

        assertNothingIsSaved();
    }

    @Test
    void aCodeOfAnotherFormIsUnknown() {
        assertInvalid(() -> groupJoining.preview(learnerAnna, "KKKKKKK"), new Violation("code", "unknown"));
        assertInvalid(() -> groupJoining.preview(learnerAnna, "KKKKKKKKK"), new Violation("code", "unknown"));
        assertInvalid(() -> groupJoining.preview(learnerAnna, "KKKKKKKO"), new Violation("code", "unknown"));
    }

    @Test
    void theFaultsOfTheCodeAndOfTheNameComeInOneAnswerAndNothingIsLocked() {
        assertInvalid(
                () -> groupJoining.join(learnerAnna, sessionOfAnna, "", " "),
                new Violation("code", "not-blank"),
                new Violation("displayName", "not-blank"));
        assertInvalid(
                () -> groupJoining.join(learnerAnna, sessionOfAnna, "abc", "a".repeat(101)),
                new Violation("code", "unknown"),
                new Violation("displayName", "size"));

        assertThat(groups.registration.lockedUsers).isEmpty();
        assertThat(groups.lockedGroups).isEmpty();
        assertThat(anna.getDisplayName()).isEqualTo("Anna");
    }

    @Test
    void anAccountWithoutANameNeedsOneOnlyWhenTheInvitationWorks() {
        ReflectionTestUtils.setField(anna, "displayName", null);
        ReflectionTestUtils.setField(invitation, "revokedAt", NOW);

        assertInvalid(
                () -> groupJoining.join(learnerAnna, sessionOfAnna, "NNNNNNNN", null),
                new Violation("code", "unknown"));
        assertRefused(() -> groupJoining.join(learnerAnna, sessionOfAnna, CODE, null), ErrorCode.INVITATION_REVOKED);

        ReflectionTestUtils.setField(invitation, "revokedAt", null);
        assertInvalid(
                () -> groupJoining.join(learnerAnna, sessionOfAnna, CODE, null),
                new Violation("displayName", "not-blank"));
        assertNothingIsSaved();
    }

    @Test
    void aNameSentWithTheJoiningIsSavedToTheAccount() {
        ReflectionTestUtils.setField(anna, "displayName", null);

        Membership membership = groupJoining.join(learnerAnna, sessionOfAnna, CODE, "  Anna Petrova ");

        assertThat(membership.created()).isTrue();
        assertThat(anna.getDisplayName()).isEqualTo("Anna Petrova");
        assertThat(groups.registration.lockedUsers).containsExactly(ANNA, ANNA, ANNA);
    }

    @Test
    void aGroupGoneBeforeItsRowIsLockedIsAnsweredAsACodeOfNoInvitation() {
        groups.theGroupIsGoneAtTheLock = true;

        assertInvalid(
                () -> groupJoining.join(learnerAnna, sessionOfAnna, CODE, null), new Violation("code", "unknown"));

        assertNothingIsSaved();
    }

    @Test
    void aSessionLetInByAPasswordTheAccountNoLongerHasJoinsNothingAndLocksNoGroup() {
        anna.changePasswordHash("hashed:the password set on another device");

        assertRefused(() -> groupJoining.join(learnerAnna, sessionOfAnna, CODE, "Anna P."), ErrorCode.UNAUTHENTICATED);

        assertThat(anna.getDisplayName()).isEqualTo("Anna");
        assertThat(groups.lockedGroups).isEmpty();
        assertNothingIsSaved();
    }

    @Test
    void aPersonWhoDoesNotLearnYetBeginsToLearnAndTheOtherDevicesGetTheRole() {
        ReflectionTestUtils.setField(anna, "teaches", true);
        ReflectionTestUtils.setField(anna, "learns", false);
        String onAnotherDevice = groups.registration.sessions.sessionOf(ANNA);
        SignedInUser teacherAnna = new SignedInUser(ANNA, EMAIL, Set.of(Role.TEACHER));

        try (CapturedLog log = CapturedLog.of(Learning.class)) {
            Membership membership = groupJoining.join(teacherAnna, sessionOfAnna, CODE, null);

            SignedInUser bothRoles = new SignedInUser(ANNA, EMAIL, Set.of(Role.TEACHER, Role.LEARNER));
            assertThat(membership.newLearner()).isEqualTo(bothRoles);
            assertThat(anna.isLearns()).isTrue();
            assertThat(rememberedBy(onAnotherDevice).getAuthentication().getPrincipal())
                    .isEqualTo(bothRoles);
            assertThat(log.lines()).containsExactly("INFO learning-start: user " + ANNA);
        }
    }

    @Test
    void aPersonWhoLearnsAlreadyIsNoNewLearnerAndNoSessionIsTouched() {
        String onAnotherDevice = groups.registration.sessions.sessionOf(ANNA);

        try (CapturedLog log = CapturedLog.of(Learning.class)) {
            Membership membership = groupJoining.join(learnerAnna, sessionOfAnna, CODE, null);

            assertThat(membership.newLearner()).isNull();
            assertThat(rememberedBy(onAnotherDevice)).isNull();
            assertThat(log.lines()).isEmpty();
        }
    }

    @Test
    void aRefusedJoiningLeavesTheRoleAsItWasAndTouchesNoSession() {
        ReflectionTestUtils.setField(anna, "learns", false);
        ReflectionTestUtils.setField(invitation, "revokedAt", NOW);
        String onAnotherDevice = groups.registration.sessions.sessionOf(ANNA);

        assertRefused(() -> groupJoining.join(learnerAnna, sessionOfAnna, CODE, null), ErrorCode.INVITATION_REVOKED);

        assertThat(anna.isLearns()).isFalse();
        assertThat(rememberedBy(onAnotherDevice)).isNull();
    }

    @Test
    void aNewMembershipIsWrittenToTheLogWithTheNumberOfThePersonOnly() {
        try (CapturedLog log = CapturedLog.of(GroupJoining.class)) {
            groupJoining.join(learnerAnna, sessionOfAnna, CODE, "Anna Petrova");
            groupJoining.join(learnerAnna, sessionOfAnna, CODE, null);

            assertThat(log.lines()).containsExactly("INFO group-join: user " + ANNA);
            assertThat(log.fieldsOf(0))
                    .containsExactly("event.action=group-join", "event.outcome=success", "user.id=" + ANNA);
            assertThat(log.everything())
                    .doesNotContain("Anna", "Boris", "Tuesday", EMAIL, CODE, GROUP, FIRST_PUBLIC_CODE);
        }
    }

    @Test
    void everyCodeIsCountedAndTheFourthInARowIsRefusedWithThePauseAndWrittenToTheLog() {
        assertInvalid(() -> groupJoining.preview(learnerAnna, ""), new Violation("code", "not-blank"));
        assertInvalid(() -> groupJoining.preview(learnerAnna, "abc"), new Violation("code", "unknown"));
        groupJoining.preview(learnerAnna, CODE);

        try (CapturedLog log = CapturedLog.of(GroupJoining.class)) {
            assertThatThrownBy(() -> groupJoining.join(learnerAnna, sessionOfAnna, CODE, null))
                    .isInstanceOfSatisfying(RefusalException.class, refusal -> {
                        assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS);
                        assertThat(refusal.getRetryAfter()).isEqualTo(Duration.ofSeconds(60));
                    });

            assertThat(log.lines())
                    .containsExactly("WARN invitation-code refused: auth.too-many-attempts, user " + ANNA);
            assertThat(log.everything()).doesNotContain(EMAIL, CODE);
        }
        assertThat(groups.registration.lockedUsers).isEmpty();
        assertNothingIsSaved();
    }

    @Test
    void aNewMembershipClearsTheCountOfCodes() {
        assertInvalid(() -> groupJoining.preview(learnerAnna, "NNNNNNNN"), new Violation("code", "unknown"));
        assertInvalid(() -> groupJoining.preview(learnerAnna, "NNNNNNNN"), new Violation("code", "unknown"));

        groupJoining.join(learnerAnna, sessionOfAnna, CODE, null);

        assertThat(groups.registration.attempts.rows).isEmpty();
        assertThat(groupJoining.preview(learnerAnna, CODE).groupName()).isEqualTo("Tuesday evening");
    }

    @Test
    void aJoiningThatAddsNoMembershipLeavesTheCountAsItIs() {
        groupJoining.join(learnerAnna, sessionOfAnna, CODE, null);
        assertInvalid(() -> groupJoining.preview(learnerAnna, "NNNNNNNN"), new Violation("code", "unknown"));

        groupJoining.join(learnerAnna, sessionOfAnna, CODE, null);

        assertThat(groups.registration.attempts.rows)
                .singleElement()
                .extracting(FailedAttempt::getFailures)
                .isEqualTo(2);
    }

    private String locks() {
        return "account " + groups.registration.lockedUsers.size() + ", group " + groups.lockedGroups.size() + ", link "
                + groups.lockedLinks.size();
    }

    private void assertNothingIsSaved() {
        assertThat(groups.savedLinks).isEmpty();
        assertThat(groups.savedMemberships).isEmpty();
        assertThat(groups.savedBreaks).isEmpty();
    }

    private SecurityContext rememberedBy(String sessionId) {
        return groups.registration
                .sessions
                .findById(sessionId)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
    }

    private static void assertInvalid(Runnable action, Violation... faults) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal -> assertThat(refusal.getViolations()).containsExactly(faults));
    }

    private static void assertRefused(Runnable action, ErrorCode reason) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(reason));
    }
}
