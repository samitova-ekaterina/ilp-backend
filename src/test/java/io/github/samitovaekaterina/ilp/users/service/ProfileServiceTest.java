package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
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

        assertThat(profile).isEqualTo(new Profile(EMAIL, null, "ru", "Europe/Vilnius", false, false));
    }

    @Test
    void theNameTheConfirmedAddressAndTheWaitingQuestionAreShownAsTheyAreInTheAccount() {
        ReflectionTestUtils.setField(owner, "displayName", "Anna");
        ReflectionTestUtils.setField(owner, "emailConfirmedAt", Instant.parse("2026-12-01T08:00:00Z"));
        ReflectionTestUtils.setField(owner, "statisticsConsentQuestionPending", true);

        Profile profile = service.findProfile(TestRegistration.ID_OF_THE_OWNER);

        assertThat(profile).isEqualTo(new Profile(EMAIL, "Anna", "ru", "Europe/Vilnius", true, true));
    }

    @Test
    void aSessionWhoseAccountIsGoneIsAnsweredAsNotSignedIn() {
        assertThatThrownBy(() -> service.findProfile(999L))
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }
}
