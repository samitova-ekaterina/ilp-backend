package io.github.samitovaekaterina.ilp.groups.service;

import static io.github.samitovaekaterina.ilp.groups.TestGroups.FIRST_INVITATION_CODE;
import static io.github.samitovaekaterina.ilp.groups.TestGroups.FIRST_PUBLIC_CODE;
import static io.github.samitovaekaterina.ilp.groups.TestGroups.NEXT_INVITATION_CODE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.groups.TestGroups;
import io.github.samitovaekaterina.ilp.groups.model.GroupMembership;
import io.github.samitovaekaterina.ilp.groups.model.Invitation;
import io.github.samitovaekaterina.ilp.groups.model.LearningLink;
import io.github.samitovaekaterina.ilp.groups.model.StudyGroup;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

class TeacherGroupsTest {

    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;

    private static final long BORIS = TestRegistration.ID_OF_ANOTHER_ACCOUNT;

    private static final long CARL = 9;

    private static final Instant NOW = TestRegistration.NOW;

    private static final Duration FOURTEEN_DAYS = Duration.ofDays(14);

    private final TestGroups groups = new TestGroups();

    private final TeacherGroups teacherGroups = groups.teacherGroups();

    private final AppUser anna =
            groups.registration.alreadyRegistered("anna@example.com", TestRegistration.ID_OF_RUSSIAN);

    private final RequestSession sessionOfAnna = groups.registration.signedIn(ANNA);

    @Test
    void aGroupIsCreatedWithItsFirstInvitationForTheTimeOfTheSettings() {
        anna.changeDisplayName("Anna");

        OwnGroup group = teacherGroups.create(ANNA, sessionOfAnna, "  Tuesday evening ", "en", null);

        assertThat(group)
                .isEqualTo(new OwnGroup(
                        FIRST_PUBLIC_CODE,
                        "Tuesday evening",
                        "en",
                        NOW,
                        new CurrentInvitation(FIRST_INVITATION_CODE, NOW.plus(FOURTEEN_DAYS)),
                        List.of()));
        StudyGroup saved = groups.savedGroups.getFirst();
        assertThat(groups.savedGroups).containsExactly(saved);
        assertThat(saved.getTeacherUserId()).isEqualTo(ANNA);
        assertThat(saved.getStudyLanguageId()).isEqualTo(TestGroups.ID_OF_ENGLISH);
        assertThat(groups.notRevokedOf(saved)).hasSize(1);
        assertThat(groups.savedInvitations).hasSize(1);
    }

    @Test
    void theMomentOfCreationIsReadOnlyAfterTheAccountIsLocked() {
        anna.changeDisplayName("Anna");
        List<Integer> locksAtEachReading = new ArrayList<>();
        groups.clock.onEachReading(() -> locksAtEachReading.add(groups.registration.lockedUsers.size()));

        teacherGroups.create(ANNA, sessionOfAnna, "Tuesday evening", "en", null);

        assertThat(groups.registration.lockedUsers).containsExactly(ANNA);
        assertThat(locksAtEachReading).containsExactly(1);
    }

    @Test
    void everyFaultOfTheFormComesInOneAnswerAndNothingIsSaved() {
        assertInvalid(
                () -> teacherGroups.create(ANNA, sessionOfAnna, " ", "xx", "a".repeat(101)),
                new Violation("name", "not-blank"),
                new Violation("studyLanguage", "unknown"),
                new Violation("displayName", "size"));

        assertThat(groups.savedGroups).isEmpty();
        assertThat(groups.savedInvitations).isEmpty();
        assertThat(anna.getDisplayName()).isNull();
    }

    @Test
    void theNameOfAGroupFollowsTheRuleOfNames() {
        anna.changeDisplayName("Anna");

        assertInvalid(
                () -> teacherGroups.create(ANNA, sessionOfAnna, null, "en", null), new Violation("name", "not-blank"));
        assertInvalid(
                () -> teacherGroups.create(ANNA, sessionOfAnna, "b".repeat(101), "en", null),
                new Violation("name", "size"));
        assertThat(groups.savedGroups).isEmpty();
    }

    @Test
    void aGroupWithoutALanguageHasThatFieldNotFilledIn() {
        anna.changeDisplayName("Anna");

        assertInvalid(
                () -> teacherGroups.create(ANNA, sessionOfAnna, "Tuesday evening", null, null),
                new Violation("studyLanguage", "not-blank"));
        assertInvalid(
                () -> teacherGroups.create(ANNA, sessionOfAnna, "Tuesday evening", "  ", null),
                new Violation("studyLanguage", "not-blank"));
        assertThat(groups.savedGroups).isEmpty();
    }

    @Test
    void theFirstGroupOfAnAccountWithoutANameNeedsTheNameOfTheTeacher() {
        assertInvalid(
                () -> teacherGroups.create(ANNA, sessionOfAnna, "Tuesday evening", "en", null),
                new Violation("displayName", "not-blank"));

        assertThat(groups.savedGroups).isEmpty();
    }

    @Test
    void theMissingNameOfTheTeacherIsNamedTogetherWithTheOtherFaults() {
        assertInvalid(
                () -> teacherGroups.create(ANNA, sessionOfAnna, "", "en", null),
                new Violation("name", "not-blank"),
                new Violation("displayName", "not-blank"));
    }

    @Test
    void anEmptyNameOfTheTeacherIsNamedOnceThoughTheAccountHasNoName() {
        assertInvalid(
                () -> teacherGroups.create(ANNA, sessionOfAnna, "Tuesday evening", "en", "   "),
                new Violation("displayName", "not-blank"));
    }

    @Test
    void aNameSentWithAGroupIsSavedToTheAccount() {
        teacherGroups.create(ANNA, sessionOfAnna, "Tuesday evening", "en", "  Anna Petrova ");

        assertThat(anna.getDisplayName()).isEqualTo("Anna Petrova");
        assertThat(groups.savedGroups).hasSize(1);

        teacherGroups.create(ANNA, sessionOfAnna, "Thursday morning", "en", "Anna P.");

        assertThat(anna.getDisplayName()).isEqualTo("Anna P.");
        assertThat(groups.savedGroups).hasSize(2);
    }

    @Test
    void aSessionLetInByAPasswordTheAccountNoLongerHasCreatesNothing() {
        anna.changePasswordHash("hashed:the password set on another device");

        assertRefused(
                () -> teacherGroups.create(ANNA, sessionOfAnna, "Tuesday evening", "en", "Anna"),
                ErrorCode.UNAUTHENTICATED);

        assertThat(groups.savedGroups).isEmpty();
        assertThat(anna.getDisplayName()).isNull();
    }

    @Test
    void theCreationIsWrittenToTheLogWithTheNumberOfTheTeacherOnly() {
        try (CapturedLog log = CapturedLog.of(TeacherGroups.class)) {
            teacherGroups.create(ANNA, sessionOfAnna, "Tuesday evening", "en", "Anna Petrova");

            assertThat(log.lines()).containsExactly("INFO group-create: user " + ANNA);
            assertThat(log.fieldsOf(0))
                    .containsExactly("event.action=group-create", "event.outcome=success", "user.id=" + ANNA);
            assertThat(log.everything())
                    .doesNotContain("Anna", "Tuesday", "anna@example.com", FIRST_PUBLIC_CODE, FIRST_INVITATION_CODE);
        }
    }

    @Test
    void aRefusedFormGetsNothingIntoTheLog() {
        try (CapturedLog log = CapturedLog.of(TeacherGroups.class)) {
            assertThatThrownBy(() -> teacherGroups.create(ANNA, sessionOfAnna, "", "en", "Anna"))
                    .isInstanceOf(InvalidInputException.class);

            assertThat(log.lines()).isEmpty();
        }
    }

    // The source of codes gives the short value of the group first and then the code of its invitation.
    @Test
    void whenTheFirstCodeOfAnInvitationIsTakenTheGroupGetsTheNextOne() {
        StudyGroup ofBoris = groups.groupOf(BORIS, "ZZZZZZZZZZ", "Monday", NOW);
        groups.invitationOf(ofBoris, FIRST_INVITATION_CODE, NOW.plus(Duration.ofDays(1)));
        anna.changeDisplayName("Anna");

        OwnGroup group = teacherGroups.create(ANNA, sessionOfAnna, "Tuesday evening", "en", null);

        assertThat(group.invitation().code()).isEqualTo(NEXT_INVITATION_CODE);
    }

    @Test
    void whenTheFirstShortValueIsTakenTheGroupGetsTheNextOne() {
        groups.groupOf(BORIS, FIRST_PUBLIC_CODE, "Monday", NOW);
        anna.changeDisplayName("Anna");

        OwnGroup group = teacherGroups.create(ANNA, sessionOfAnna, "Tuesday evening", "en", null);

        assertThat(group.id()).isEqualTo("CDEFGHJKMN");
    }

    @Test
    void aTeacherSeesOnlyTheOwnGroupsTheOldestFirst() {
        groups.groupOf(ANNA, "BBBBBBBBBB", "Later", NOW.plusSeconds(60));
        groups.groupOf(BORIS, "CCCCCCCCCC", "Of Boris", NOW);
        groups.groupOf(ANNA, "AAAAAAAAAA", "Earlier", NOW);

        assertThat(teacherGroups.ownGroups(ANNA))
                .containsExactly(
                        new OwnGroupInList("AAAAAAAAAA", "Earlier", "en", 0),
                        new OwnGroupInList("BBBBBBBBBB", "Later", "en", 0));
        assertThat(teacherGroups.ownGroups(TestRegistration.ID_OF_THE_NEW_USER)).isEmpty();
    }

    @Test
    void aGroupIsShownWithItsInvitationAlsoWhenTheTimeOfTheInvitationHasPassed() {
        StudyGroup group = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday", NOW.minus(Duration.ofDays(30)));
        groups.invitationOf(group, "KKKKKKKK", NOW.minus(Duration.ofDays(16)));

        assertThat(teacherGroups.ownGroup(ANNA, "AAAAAAAAAA"))
                .isEqualTo(new OwnGroup(
                        "AAAAAAAAAA",
                        "Tuesday",
                        "en",
                        NOW.minus(Duration.ofDays(30)),
                        new CurrentInvitation("KKKKKKKK", NOW.minus(Duration.ofDays(16))),
                        List.of()));
    }

    @Test
    void aGroupWhoseInvitationIsRevokedIsShownWithoutOne() {
        StudyGroup group = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday", NOW);
        groups.invitationOf(group, "KKKKKKKK", NOW.plus(Duration.ofDays(1)));

        teacherGroups.revokeInvitation(ANNA, "AAAAAAAAAA");

        assertThat(teacherGroups.ownGroup(ANNA, "AAAAAAAAAA").invitation()).isNull();
    }

    @Test
    void aGroupOfAnotherTeacherIsAnsweredAsOneThatDoesNotExistAndEveryAttemptIsLogged() {
        StudyGroup ofBoris = groups.groupOf(BORIS, "BBBBBBBBBB", "Of Boris", NOW);
        Invitation invitation = groups.invitationOf(ofBoris, "KKKKKKKK", NOW.plus(Duration.ofDays(3)));

        LearningLink ofALearner = groups.linkOf(TestRegistration.ID_OF_THE_NEW_USER, BORIS, "EEEEEEEEEE", null);
        GroupMembership membership = groups.membershipOf(ofALearner, ofBoris);

        try (CapturedLog log = CapturedLog.of(StudyGroups.class)) {
            assertRefused(() -> teacherGroups.ownGroup(ANNA, "BBBBBBBBBB"), ErrorCode.NOT_FOUND);
            assertRefused(() -> teacherGroups.rename(ANNA, "BBBBBBBBBB", "Mine now"), ErrorCode.NOT_FOUND);
            assertRefused(() -> teacherGroups.renewInvitation(ANNA, "BBBBBBBBBB"), ErrorCode.NOT_FOUND);
            assertRefused(() -> teacherGroups.revokeInvitation(ANNA, "BBBBBBBBBB"), ErrorCode.NOT_FOUND);
            assertRefused(() -> teacherGroups.removeMember(ANNA, "BBBBBBBBBB", "EEEEEEEEEE"), ErrorCode.NOT_FOUND);

            String line = "WARN group-access refused: auth.forbidden, user " + ANNA;
            assertThat(log.lines()).containsExactly(line, line, line, line, line);
            assertThat(log.fieldsOf(0))
                    .containsExactly(
                            "event.action=group-access",
                            "event.outcome=failure",
                            "event.reason=auth.forbidden",
                            "user.id=" + ANNA);
            assertThat(log.everything()).doesNotContain("BBBBBBBBBB", "Of Boris", "KKKKKKKK");
        }
        assertThat(ofBoris.getName()).isEqualTo("Of Boris");
        assertThat(invitation.getRevokedAt()).isNull();
        assertThat(groups.savedInvitations).containsExactly(invitation);
        assertThat(membership.getLeftAt()).isNull();
        assertThat(groups.lockedGroups).isEmpty();
    }

    @Test
    void aGroupThatDoesNotExistIsAnsweredTheSameWithoutALineInTheLog() {
        try (CapturedLog log = CapturedLog.of(StudyGroups.class)) {
            assertRefused(() -> teacherGroups.ownGroup(ANNA, "NNNNNNNNNN"), ErrorCode.NOT_FOUND);
            assertRefused(() -> teacherGroups.rename(ANNA, "NNNNNNNNNN", "A name"), ErrorCode.NOT_FOUND);
            assertRefused(() -> teacherGroups.renewInvitation(ANNA, "NNNNNNNNNN"), ErrorCode.NOT_FOUND);
            assertRefused(() -> teacherGroups.revokeInvitation(ANNA, "NNNNNNNNNN"), ErrorCode.NOT_FOUND);
            assertRefused(() -> teacherGroups.removeMember(ANNA, "NNNNNNNNNN", "EEEEEEEEEE"), ErrorCode.NOT_FOUND);

            assertThat(log.lines()).isEmpty();
        }
    }

    @Test
    void aGroupShowsTheLearnersInItNowByTheTimeOfJoiningWithoutTheirAddresses() {
        StudyGroup group = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday", NOW.minus(Duration.ofDays(30)));
        AppUser boris = groups.registration.anotherAccount("boris@example.com");
        boris.changeDisplayName("Boris");
        AppUser carl = groups.registration.alreadyRegistered("carl@example.com", TestRegistration.ID_OF_RUSSIAN);
        ReflectionTestUtils.setField(carl, "id", CARL);
        LearningLink ofBoris = groups.linkOf(BORIS, ANNA, "EEEEEEEEEE", null);
        LearningLink ofCarl = groups.linkOf(CARL, ANNA, "FFFFFFFFFF", null);
        LearningLink ofOneWhoLeft = groups.linkOf(TestRegistration.ID_OF_THE_NEW_USER, ANNA, "GGGGGGGGGG", null);
        groups.membershipOf(ofBoris, group, NOW.minus(Duration.ofDays(2)));
        groups.membershipOf(ofCarl, group, NOW.minus(Duration.ofDays(9)));
        groups.membershipOf(ofOneWhoLeft, group, NOW.minus(Duration.ofDays(20))).leave(NOW.minus(Duration.ofDays(1)));

        assertThat(teacherGroups.ownGroup(ANNA, "AAAAAAAAAA").members())
                .containsExactly(
                        new Member("FFFFFFFFFF", null, NOW.minus(Duration.ofDays(9))),
                        new Member("EEEEEEEEEE", "Boris", NOW.minus(Duration.ofDays(2))));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 10})
    void theLanguagesOfTheListOfGroupsAreReadOnceWhateverTheNumberOfGroups(int count) {
        for (int i = 0; i < count; i++) {
            groups.groupOf(ANNA, "GROUP" + i, "Group " + i, NOW.plusSeconds(i));
        }

        assertThat(teacherGroups.ownGroups(ANNA))
                .hasSize(count)
                .extracting(OwnGroupInList::studyLanguage)
                .containsOnly("en");
        assertThat(groups.registration.languageReadings).containsExactly("findByIdIn");
    }

    @Test
    void theListOfGroupsInTwoLanguagesGetsBothCodesFromOneReading() {
        groups.groupOf(ANNA, "AAAAAAAAAA", "In English", NOW);
        StudyGroup inRussian = groups.groupOf(ANNA, "BBBBBBBBBB", "In Russian", NOW.plusSeconds(60));
        ReflectionTestUtils.setField(inRussian, "studyLanguageId", TestRegistration.ID_OF_RUSSIAN);

        assertThat(teacherGroups.ownGroups(ANNA))
                .extracting(OwnGroupInList::studyLanguage)
                .containsExactly("en", "ru");
        assertThat(groups.registration.languageReadings).containsExactly("findByIdIn");
    }

    @Test
    void theListOfGroupsCountsTheLearnersInEachGroupNow() {
        StudyGroup tuesday = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday", NOW.minus(Duration.ofDays(30)));
        groups.groupOf(ANNA, "CCCCCCCCCC", "Thursday", NOW.minus(Duration.ofDays(20)));
        groups.membershipOf(groups.linkOf(BORIS, ANNA, "EEEEEEEEEE", null), tuesday);
        groups.membershipOf(groups.linkOf(CARL, ANNA, "FFFFFFFFFF", null), tuesday);
        groups.membershipOf(groups.linkOf(TestRegistration.ID_OF_THE_NEW_USER, ANNA, "GGGGGGGGGG", null), tuesday)
                .leave(NOW.minus(Duration.ofDays(1)));

        assertThat(teacherGroups.ownGroups(ANNA))
                .extracting(OwnGroupInList::memberCount)
                .containsExactly(2L, 0L);
    }

    @Test
    void aTeacherRemovesALearnerAndTheLinkEndsWhenItWasTheLastGroupOfTheTeacherInTheLanguage() {
        StudyGroup tuesday = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday", NOW.minus(Duration.ofDays(30)));
        StudyGroup thursday = groups.groupOf(ANNA, "CCCCCCCCCC", "Thursday", NOW.minus(Duration.ofDays(20)));
        LearningLink ofBoris = groups.linkOf(BORIS, ANNA, "EEEEEEEEEE", null);
        GroupMembership inTuesday = groups.membershipOf(ofBoris, tuesday);
        GroupMembership inThursday = groups.membershipOf(ofBoris, thursday);

        teacherGroups.removeMember(ANNA, "AAAAAAAAAA", "EEEEEEEEEE");

        assertThat(inTuesday.getLeftAt()).isEqualTo(NOW);
        assertThat(ofBoris.getEndedAt()).isNull();

        teacherGroups.removeMember(ANNA, "CCCCCCCCCC", "EEEEEEEEEE");

        assertThat(inThursday.getLeftAt()).isEqualTo(NOW);
        assertThat(ofBoris.getEndedAt()).isEqualTo(NOW);
        assertThat(groups.locksInOrder)
                .containsExactly(
                        "group " + tuesday.getId(),
                        "link " + ofBoris.getId(),
                        "group " + thursday.getId(),
                        "link " + ofBoris.getId());
    }

    @Test
    void aLearnerWhoIsNotInTheGroupIsNotFoundAndNothingChanges() {
        StudyGroup tuesday = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday", NOW.minus(Duration.ofDays(30)));
        StudyGroup thursday = groups.groupOf(ANNA, "CCCCCCCCCC", "Thursday", NOW.minus(Duration.ofDays(20)));
        GroupMembership inThursday = groups.membershipOf(groups.linkOf(BORIS, ANNA, "EEEEEEEEEE", null), thursday);

        assertRefused(() -> teacherGroups.removeMember(ANNA, "AAAAAAAAAA", "EEEEEEEEEE"), ErrorCode.NOT_FOUND);
        assertRefused(() -> teacherGroups.removeMember(ANNA, "AAAAAAAAAA", "NNNNNNNNNN"), ErrorCode.NOT_FOUND);

        assertThat(inThursday.getLeftAt()).isNull();
        assertThat(groups.lockedGroups).containsExactly(tuesday.getId());
    }

    @Test
    void aGroupGoneBeforeItsRowIsLockedIsAnsweredAsOneThatDoesNotExist() {
        groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday", NOW);
        groups.theGroupIsGoneAtTheLock = true;

        assertRefused(() -> teacherGroups.rename(ANNA, "AAAAAAAAAA", "Thursday"), ErrorCode.NOT_FOUND);
    }

    @Test
    void aGroupIsRenamedUnderTheLockOfItsRow() {
        StudyGroup group = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday", NOW);

        teacherGroups.rename(ANNA, "AAAAAAAAAA", "  Thursday morning ");

        assertThat(group.getName()).isEqualTo("Thursday morning");
        assertThat(groups.lockedGroups).containsExactly(group.getId());
    }

    @Test
    void aNameThatBreaksTheRuleRenamesNothingAndLocksNothing() {
        StudyGroup group = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday", NOW);

        assertInvalid(() -> teacherGroups.rename(ANNA, "AAAAAAAAAA", " "), new Violation("name", "not-blank"));
        assertInvalid(() -> teacherGroups.rename(ANNA, "AAAAAAAAAA", null), new Violation("name", "not-blank"));
        assertInvalid(() -> teacherGroups.rename(ANNA, "AAAAAAAAAA", "c".repeat(101)), new Violation("name", "size"));

        assertThat(group.getName()).isEqualTo("Tuesday");
        assertThat(groups.lockedGroups).isEmpty();
    }

    @Test
    void aRenewalRevokesTheEarlierInvitationAtTheMomentReadAfterTheLockAndGivesANewOne() {
        StudyGroup group = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday", NOW.minus(Duration.ofDays(20)));
        Invitation earlier = groups.invitationOf(group, "KKKKKKKK", NOW.minus(Duration.ofDays(6)));
        groups.clock.advance(Duration.ofMinutes(5));
        Instant moment = NOW.plus(Duration.ofMinutes(5));
        List<Integer> locksAtEachReading = new ArrayList<>();
        groups.clock.onEachReading(() -> locksAtEachReading.add(groups.lockedGroups.size()));

        CurrentInvitation renewed = teacherGroups.renewInvitation(ANNA, "AAAAAAAAAA");

        assertThat(earlier.getRevokedAt()).isEqualTo(moment);
        Invitation current = groups.notRevokedOf(group).getFirst();
        assertThat(groups.notRevokedOf(group)).containsExactly(current);
        assertThat(renewed).isEqualTo(new CurrentInvitation(current.getCode(), moment.plus(FOURTEEN_DAYS)));
        assertThat(current.getCode()).isNotEqualTo("KKKKKKKK").hasSize(8);
        assertThat(current.getValidUntil()).isEqualTo(moment.plus(FOURTEEN_DAYS));
        assertThat(groups.lockedGroups).containsExactly(group.getId());
        assertThat(locksAtEachReading).containsExactly(1);
    }

    @Test
    void aRenewalGivesAGroupWithARevokedInvitationANewOne() {
        StudyGroup group = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday", NOW);
        groups.invitationOf(group, "KKKKKKKK", NOW.plus(Duration.ofDays(1)));
        teacherGroups.revokeInvitation(ANNA, "AAAAAAAAAA");

        CurrentInvitation renewed = teacherGroups.renewInvitation(ANNA, "AAAAAAAAAA");

        assertThat(groups.notRevokedOf(group))
                .singleElement()
                .satisfies(current -> assertThat(current.getCode()).isEqualTo(renewed.code()));
        assertThat(groups.savedInvitations).hasSize(2);
    }

    @Test
    void aRevocationTakesTheMomentReadAfterTheLockAndASecondOneChangesNothing() {
        StudyGroup group = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday", NOW);
        Invitation current = groups.invitationOf(group, "KKKKKKKK", NOW.plus(Duration.ofDays(1)));
        groups.clock.advance(Duration.ofMinutes(5));
        Instant moment = NOW.plus(Duration.ofMinutes(5));
        List<Integer> locksAtEachReading = new ArrayList<>();
        groups.clock.onEachReading(() -> locksAtEachReading.add(groups.lockedGroups.size()));

        teacherGroups.revokeInvitation(ANNA, "AAAAAAAAAA");
        groups.clock.advance(Duration.ofMinutes(1));
        teacherGroups.revokeInvitation(ANNA, "AAAAAAAAAA");

        assertThat(current.getRevokedAt()).isEqualTo(moment);
        assertThat(groups.notRevokedOf(group)).isEmpty();
        assertThat(groups.lockedGroups).containsExactly(group.getId(), group.getId());
        assertThat(locksAtEachReading).containsExactly(1, 2);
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
