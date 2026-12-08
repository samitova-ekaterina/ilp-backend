package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import org.junit.jupiter.api.Test;

class AccountPasswordMarksTest {

    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;

    private final TestRegistration registration = new TestRegistration();

    private final AccountPasswordMarks marks = new AccountPasswordMarks(registration.accounts());

    private final AppUser anna = registration.alreadyRegistered("anna@example.com", TestRegistration.ID_OF_RUSSIAN);

    @Test
    void theMarkIsOfThePasswordTheAccountHasNow() {
        assertThat(marks.currentOf(ANNA)).contains(PasswordMark.of(anna.getPasswordHash()));

        anna.changePasswordHash("another-hash");

        assertThat(marks.currentOf(ANNA)).contains(PasswordMark.of("another-hash"));
    }

    @Test
    void anAccountThatIsGoneHasNoMark() {
        assertThat(marks.currentOf(999L)).isEmpty();
    }

    @Test
    void askingForTheMarkLocksNoRow() {
        marks.currentOf(ANNA);

        assertThat(registration.lockedUsers).isEmpty();
    }
}
