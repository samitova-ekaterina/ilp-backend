package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ProfileServiceTest {

    private static final String EMAIL = "anna.learner@example.com";

    private final TestRegistration registration = new TestRegistration();

    private final ProfileService service = registration.profiles();

    private final AppUser owner = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    @Test
    void aNewAccountHasNoNameAnUnconfirmedAddressAndNoQuestionWaiting() {
        Profile profile = service.findProfile(TestRegistration.ID_OF_THE_OWNER);

        assertThat(profile).isEqualTo(new Profile(EMAIL, null, "ru", "Europe/Vilnius", false, false, false));
    }

    @Test
    void theNameTheConfirmedAddressAndTheWaitingQuestionAreShownAsTheyAreInTheAccount() {
        ReflectionTestUtils.setField(owner, "displayName", "Anna");
        ReflectionTestUtils.setField(owner, "emailConfirmedAt", Instant.parse("2026-12-01T08:00:00Z"));
        ReflectionTestUtils.setField(owner, "statisticsConsentQuestionPending", true);

        Profile profile = service.findProfile(TestRegistration.ID_OF_THE_OWNER);

        assertThat(profile).isEqualTo(new Profile(EMAIL, "Anna", "ru", "Europe/Vilnius", true, true, false));
    }

    @Test
    void theProfileTellsWhetherTheStatisticsConsentIsInForceNow() {
        registration
                .statisticsConsent(new TestClock(TestRegistration.NOW))
                .answer(TestRegistration.ID_OF_THE_OWNER, true);
        assertThat(service.findProfile(TestRegistration.ID_OF_THE_OWNER).statisticsConsent())
                .isTrue();

        registration
                .statisticsConsent(new TestClock(TestRegistration.NOW))
                .answer(TestRegistration.ID_OF_THE_OWNER, false);
        assertThat(service.findProfile(TestRegistration.ID_OF_THE_OWNER).statisticsConsent())
                .isFalse();
    }

    @Test
    void theNameTheLanguageAndTheTimeZoneAreChangedAndSeenInTheProfile() {
        service.change(TestRegistration.ID_OF_THE_OWNER, "  Anna  ", "en", "Europe/Warsaw");

        assertThat(service.findProfile(TestRegistration.ID_OF_THE_OWNER))
                .isEqualTo(new Profile(EMAIL, "Anna", "en", "Europe/Warsaw", false, false, false));
    }

    @Test
    void whatIsNotSentStaysAsItIs() {
        service.change(TestRegistration.ID_OF_THE_OWNER, "Anna", null, null);
        service.change(TestRegistration.ID_OF_THE_OWNER, null, "en", null);
        service.change(TestRegistration.ID_OF_THE_OWNER, null, null, "Europe/Warsaw");
        service.change(TestRegistration.ID_OF_THE_OWNER, null, null, null);

        assertThat(service.findProfile(TestRegistration.ID_OF_THE_OWNER))
                .isEqualTo(new Profile(EMAIL, "Anna", "en", "Europe/Warsaw", false, false, false));
    }

    @Test
    void aNameOfOneHundredCharactersIsAcceptedAndOneMoreCharacterIsTooMany() {
        // One such sign takes two units of a Java string, and a person sees it as one character.
        String sign = "\uD83C\uDF3F";
        service.change(TestRegistration.ID_OF_THE_OWNER, sign.repeat(100), null, null);
        assertThat(owner.getDisplayName()).isEqualTo(sign.repeat(100));

        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, "a".repeat(101), null, null),
                new Violation("displayName", "size"));
        assertThat(owner.getDisplayName()).isEqualTo(sign.repeat(100));
    }

    @Test
    void anEmptyNameIsRefused() {
        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, "   ", null, null),
                new Violation("displayName", "not-blank"));
        assertThat(owner.getDisplayName()).isNull();
    }

    @Test
    void anUnknownLanguageAndATimeZoneThatDoesNotExistAreRefused() {
        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, null, "xx", null),
                new Violation("interfaceLanguage", "unknown"));
        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, null, null, "Mars/Olympus"),
                new Violation("timeZone", "unknown"));
        // An offset is not the name of a time zone.
        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, null, null, "+02:00"),
                new Violation("timeZone", "unknown"));
    }

    @Test
    void oneAnswerNamesEveryFaultAndNothingIsChanged() {
        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, " ", "xx", "Mars/Olympus"),
                new Violation("displayName", "not-blank"),
                new Violation("interfaceLanguage", "unknown"),
                new Violation("timeZone", "unknown"));
        assertFaults(
                () -> service.change(TestRegistration.ID_OF_THE_OWNER, "Anna", "en", "Mars/Olympus"),
                new Violation("timeZone", "unknown"));

        assertThat(service.findProfile(TestRegistration.ID_OF_THE_OWNER))
                .isEqualTo(new Profile(EMAIL, null, "ru", "Europe/Vilnius", false, false, false));
    }

    @Test
    void aChangeForAnAccountThatIsGoneIsAnsweredAsNotSignedIn() {
        assertThatThrownBy(() -> service.change(999L, "Anna", null, null))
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
