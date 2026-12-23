package io.github.samitovaekaterina.ilp.groups.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.groups.TestGroups;
import io.github.samitovaekaterina.ilp.groups.model.GroupMembership;
import io.github.samitovaekaterina.ilp.groups.model.LearningLink;
import io.github.samitovaekaterina.ilp.groups.model.StudyGroup;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class LearningLinksTest {

    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;

    private static final long BORIS = TestRegistration.ID_OF_ANOTHER_ACCOUNT;

    private static final Instant NOW = TestRegistration.NOW;

    private final TestGroups groups = new TestGroups();

    private final LearningLinks learningLinks = groups.learningLinks();

    private final AppUser anna =
            groups.registration.alreadyRegistered("anna@example.com", TestRegistration.ID_OF_RUSSIAN);

    private final AppUser boris = groups.registration.anotherAccount("boris@example.com");

    private final StudyGroup tuesday =
            groups.groupOf(BORIS, "BBBBBBBBBB", "Tuesday evening", NOW.minus(Duration.ofDays(30)));

    private final StudyGroup thursday =
            groups.groupOf(BORIS, "CCCCCCCCCC", "Thursday morning", NOW.minus(Duration.ofDays(20)));

    private final LearningLink link = groups.linkOf(ANNA, BORIS, "EEEEEEEEEE", null);

    @BeforeEach
    void bothHaveNames() {
        anna.changeDisplayName("Anna");
        boris.changeDisplayName("Boris");
    }

    @Test
    void leavingOneOfTwoGroupsEndsThatMembershipAndTheLinkGoesOn() {
        GroupMembership inTuesday = groups.membershipOf(link, tuesday);
        GroupMembership inThursday = groups.membershipOf(link, thursday);

        learningLinks.leave(ANNA, "BBBBBBBBBB");

        assertThat(inTuesday.getLeftAt()).isEqualTo(NOW);
        assertThat(inThursday.getLeftAt()).isNull();
        assertThat(link.getEndedAt()).isNull();
    }

    @Test
    void leavingTheLastGroupEndsTheLinkAtTheSameMomentWithoutTimeOfAccessAndTheRoleStays() {
        GroupMembership inTuesday = groups.membershipOf(link, tuesday);

        learningLinks.leave(ANNA, "BBBBBBBBBB");

        assertThat(inTuesday.getLeftAt()).isEqualTo(NOW);
        assertThat(link.getEndedAt()).isEqualTo(NOW);
        assertThat(link.getAccessUntil()).isNull();
        assertThat(anna.isLearns()).isTrue();
    }

    @Test
    void theGroupIsLockedBeforeTheLinkAndTheMomentIsReadAfterBoth() {
        groups.membershipOf(link, tuesday);
        List<String> locksAtEachReading = new ArrayList<>();
        groups.clock.onEachReading(() -> locksAtEachReading.add(String.join(", ", groups.locksInOrder)));

        learningLinks.leave(ANNA, "BBBBBBBBBB");

        String locks = "group " + tuesday.getId() + ", link " + link.getId();
        assertThat(String.join(", ", groups.locksInOrder)).isEqualTo(locks);
        assertThat(locksAtEachReading).containsExactly(locks);
    }

    @Test
    void aGroupThatDoesNotExistOrThatTheUserIsNotInIsNotFoundAndNothingChanges() {
        GroupMembership inTuesday = groups.membershipOf(link, tuesday);

        assertNotFound(() -> learningLinks.leave(ANNA, "NNNNNNNNNN"));
        assertNotFound(() -> learningLinks.leave(ANNA, "CCCCCCCCCC"));
        assertNotFound(() -> learningLinks.leave(TestRegistration.ID_OF_THE_NEW_USER, "BBBBBBBBBB"));

        assertThat(inTuesday.getLeftAt()).isNull();
        assertThat(link.getEndedAt()).isNull();
    }

    @Test
    void aGroupLeftAlreadyIsNotFoundTheSecondTime() {
        GroupMembership inTuesday = groups.membershipOf(link, tuesday);
        learningLinks.leave(ANNA, "BBBBBBBBBB");
        groups.clock.advance(Duration.ofMinutes(5));

        assertNotFound(() -> learningLinks.leave(ANNA, "BBBBBBBBBB"));

        assertThat(inTuesday.getLeftAt()).isEqualTo(NOW);
        assertThat(link.getEndedAt()).isEqualTo(NOW);
    }

    @Test
    void aGroupGoneBeforeItsRowIsLockedIsNotFound() {
        GroupMembership inTuesday = groups.membershipOf(link, tuesday);
        groups.theGroupIsGoneAtTheLock = true;

        assertNotFound(() -> learningLinks.leave(ANNA, "BBBBBBBBBB"));

        assertThat(inTuesday.getLeftAt()).isNull();
        assertThat(groups.lockedLinks).isEmpty();
    }

    @Test
    void theOpenLinksOfTheUserAreShownTheOldestFirstWithTheGroupsTheyAreInNow() {
        groups.membershipOf(link, thursday, NOW.minus(Duration.ofDays(2)));
        groups.membershipOf(link, tuesday, NOW.minus(Duration.ofDays(9)));
        StudyGroup left = groups.groupOf(BORIS, "DDDDDDDDDD", "Left already", NOW.minus(Duration.ofDays(40)));
        groups.membershipOf(link, left).leave(NOW.minus(Duration.ofDays(1)));
        groups.selfDirectedLinkOf(ANNA, "SSSSSSSSSS");
        groups.linkOf(ANNA, BORIS, "QQQQQQQQQQ", NOW.minus(Duration.ofDays(100)));
        groups.linkOf(TestRegistration.ID_OF_THE_NEW_USER, BORIS, "RRRRRRRRRR", null);

        assertThat(learningLinks.ownLinks(ANNA))
                .containsExactly(
                        new OwnLink(
                                "EEEEEEEEEE",
                                "with_teacher",
                                "en",
                                "Boris",
                                link.getStartedAt(),
                                List.of(
                                        new LinkGroup("BBBBBBBBBB", "Tuesday evening"),
                                        new LinkGroup("CCCCCCCCCC", "Thursday morning"))),
                        new OwnLink("SSSSSSSSSS", "self_directed", "ru", null, link.getStartedAt(), List.of()));
    }

    @Test
    void theLanguagesOfAllTheOpenLinksAreReadOnce() {
        groups.selfDirectedLinkOf(ANNA, "SSSSSSSSSS");

        assertThat(learningLinks.ownLinks(ANNA))
                .extracting(OwnLink::studyLanguage)
                .containsExactly("en", "ru");
        assertThat(groups.registration.languageReadings).containsExactly("findByIdIn");
    }

    @Test
    void aUserWithoutOpenLinksHasNone() {
        assertThat(learningLinks.ownLinks(TestRegistration.ID_OF_THE_NEW_USER)).isEmpty();
    }

    private static void assertNotFound(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test
    void onlyTheRuleOfOneOpenOwnCourseMeansThatAnotherRequestHasOpenedIt() {
        assertThat(LearningLinks.isOpenedByAnotherRequest(TestGroups.refusedBy("uq_learning_link__open_self_directed")))
                .isTrue();
        assertThat(LearningLinks.isOpenedByAnotherRequest(TestGroups.refusedBy("uq_learning_link__open_triple")))
                .isFalse();
        assertThat(LearningLinks.isOpenedByAnotherRequest(new DataIntegrityViolationException("refused")))
                .isFalse();
    }
}
