package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ProfileServiceTest {

    private static final String EMAIL = "anna.learner@example.com";

    private final TestRegistration registration = new TestRegistration();

    private final ProfileService service = registration.profiles();

    private final AppUser owner = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    private final RequestSession session = registration.signedIn(TestRegistration.ID_OF_THE_OWNER);

    @Test
    void aNewAccountHasNoNameAnUnconfirmedAddressAndNoQuestionWaiting() {
        Profile profile = service.findProfile(TestRegistration.ID_OF_THE_OWNER);

        assertThat(profile)
                .isEqualTo(new Profile(
                        EMAIL,
                        null,
                        Set.of(Role.LEARNER),
                        AgeGroup.ADULT,
                        "ru",
                        "Europe/Vilnius",
                        false,
                        false,
                        false));
    }

    @Test
    void theProfileOfAUserUnder18HasTheAgeGroup14To17() {
        ReflectionTestUtils.setField(owner, "ageGroup", AgeGroup.FROM_14_TO_17);

        assertThat(service.findProfile(TestRegistration.ID_OF_THE_OWNER).ageGroup())
                .isEqualTo(AgeGroup.FROM_14_TO_17);
    }

    @Test
    void theNameTheConfirmedAddressAndTheWaitingQuestionAreShownAsTheyAreInTheAccount() {
        ReflectionTestUtils.setField(owner, "displayName", "Anna");
        ReflectionTestUtils.setField(owner, "emailConfirmedAt", Instant.parse("2026-12-01T08:00:00Z"));
        ReflectionTestUtils.setField(owner, "statisticsConsentQuestionPending", true);

        Profile profile = service.findProfile(TestRegistration.ID_OF_THE_OWNER);

        assertThat(profile)
                .isEqualTo(new Profile(
                        EMAIL,
                        "Anna",
                        Set.of(Role.LEARNER),
                        AgeGroup.ADULT,
                        "ru",
                        "Europe/Vilnius",
                        true,
                        true,
                        false));
    }

    @Test
    void theRolesOfTheProfileAreTheOnesTheAccountHoldsNow() {
        owner.startTeaching();

        assertThat(service.findProfile(TestRegistration.ID_OF_THE_OWNER).roles())
                .containsExactlyInAnyOrder(Role.LEARNER, Role.TEACHER);
    }

    @Test
    void theProfileTellsWhetherTheStatisticsConsentIsInForceNow() {
        registration
                .statisticsConsent(new TestClock(TestRegistration.NOW))
                .answer(TestRegistration.ID_OF_THE_OWNER, session, true);
        assertThat(service.findProfile(TestRegistration.ID_OF_THE_OWNER).statisticsConsent())
                .isTrue();

        registration
                .statisticsConsent(new TestClock(TestRegistration.NOW))
                .answer(TestRegistration.ID_OF_THE_OWNER, session, false);
        assertThat(service.findProfile(TestRegistration.ID_OF_THE_OWNER).statisticsConsent())
                .isFalse();
    }

    @Test
    void theNameTheLanguageAndTheTimeZoneAreChangedAndSeenInTheProfile() {
        service.change(TestRegistration.ID_OF_THE_OWNER, session, "  Anna  ", "en", "Europe/Warsaw");

        assertThat(service.findProfile(TestRegistration.ID_OF_THE_OWNER))
                .isEqualTo(new Profile(
                        EMAIL,
                        "Anna",
                        Set.of(Role.LEARNER),
                        AgeGroup.ADULT,
                        "en",
                        "Europe/Warsaw",
                        false,
                        false,
                        false));
    }

    @Test
    void whatIsNotSentStaysAsItIs() {
        service.change(TestRegistration.ID_OF_THE_OWNER, session, "Anna", null, null);
        service.change(TestRegistration.ID_OF_THE_OWNER, session, null, "en", null);
        service.change(TestRegistration.ID_OF_THE_OWNER, session, null, null, "Europe/Warsaw");
        service.change(TestRegistration.ID_OF_THE_OWNER, session, null, null, null);

        assertThat(service.findProfile(TestRegistration.ID_OF_THE_OWNER))
                .isEqualTo(new Profile(
                        EMAIL,
                        "Anna",
                        Set.of(Role.LEARNER),
                        AgeGroup.ADULT,
                        "en",
                        "Europe/Warsaw",
                        false,
                        false,
                        false));
    }

    @Test
    void aNameOfOneHundredCharactersIsAcceptedAndOneMoreCharacterIsTooMany() {
        // One such sign takes two units of a Java string, and a user sees it as one character.
        String sign = "\uD83C\uDF3F";
        service.change(TestRegistration.ID_OF_THE_OWNER, session, sign.repeat(100), null, null);
        assertThat(owner.getDisplayName()).isEqualTo(sign.repeat(100));

        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, session, "a".repeat(101), null, null),
                new Violation("displayName", "size"));
        assertThat(owner.getDisplayName()).isEqualTo(sign.repeat(100));
    }

    @Test
    void anEmptyNameIsRefused() {
        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, session, "   ", null, null),
                new Violation("displayName", "not-blank"));
        assertThat(owner.getDisplayName()).isNull();
    }

    @Test
    void anUnknownLanguageAndATimeZoneThatDoesNotExistAreRefused() {
        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, session, null, "xx", null),
                new Violation("interfaceLanguage", "unknown"));
        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, session, null, null, "Mars/Olympus"),
                new Violation("timeZone", "unknown"));
        // An offset is not the name of a time zone.
        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, session, null, null, "+02:00"),
                new Violation("timeZone", "unknown"));
    }

    @Test
    void oneAnswerNamesEveryFaultAndNothingIsChanged() {
        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, session, " ", "xx", "Mars/Olympus"),
                new Violation("displayName", "not-blank"),
                new Violation("interfaceLanguage", "unknown"),
                new Violation("timeZone", "unknown"));
        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, session, "Anna", "en", "Mars/Olympus"),
                new Violation("timeZone", "unknown"));

        assertThat(service.findProfile(TestRegistration.ID_OF_THE_OWNER))
                .isEqualTo(new Profile(
                        EMAIL,
                        null,
                        Set.of(Role.LEARNER),
                        AgeGroup.ADULT,
                        "ru",
                        "Europe/Vilnius",
                        false,
                        false,
                        false));
    }

    @Test
    void aSessionLetInByThePasswordBeforeItWasChangedOnAnotherDeviceChangesNothingInTheProfile() {
        owner.changePasswordHash("hashed:the password set on another device");

        assertThatThrownBy(
                        () -> service.change(TestRegistration.ID_OF_THE_OWNER, session, "Anna", "en", "Europe/Warsaw"))
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));

        assertThat(owner.getDisplayName()).isNull();
        assertThat(owner.getInterfaceLanguageId()).isEqualTo(TestRegistration.ID_OF_RUSSIAN);
        assertThat(owner.getTimeZone()).isEqualTo("Europe/Vilnius");
    }

    @Test
    void aChangeForAnAccountThatIsGoneIsAnsweredAsNotSignedIn() {
        assertThatThrownBy(() -> service.change(999L, session, "Anna", null, null))
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }

    private static void assertFaults(Runnable action, Violation... faults) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal -> assertThat(refusal.getViolations()).containsExactly(faults));
    }

    @Test
    void aSessionWhoseAccountIsGoneIsAnsweredAsNotSignedIn() {
        assertThatThrownBy(() -> service.findProfile(999L))
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }
}
