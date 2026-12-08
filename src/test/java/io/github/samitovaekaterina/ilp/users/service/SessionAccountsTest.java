package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class SessionAccountsTest {

    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;

    private static final String EMAIL = "anna@example.com";

    private final TestRegistration registration = new TestRegistration();

    private final SessionAccounts accounts = new SessionAccounts(registration.accounts());

    private final AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    @Test
    void aSessionShouldHoldThePersonWithTheRolesAndTheSignInDataOfThisMoment() {
        assertThat(accounts.current(ANNA))
                .contains(new SessionStart(
                        new SignedInUser(ANNA, EMAIL, Set.of(Role.LEARNER)),
                        SignInMark.of(anna.getPasswordHash(), EMAIL)));

        anna.changePasswordHash("another-hash");
        ReflectionTestUtils.setField(anna, "teaches", true);

        assertThat(accounts.current(ANNA))
                .contains(new SessionStart(
                        new SignedInUser(ANNA, EMAIL, Set.of(Role.LEARNER, Role.TEACHER)),
                        SignInMark.of("another-hash", EMAIL)));
    }

    @Test
    void anAccountThatIsGoneHasNothingForASession() {
        assertThat(accounts.current(999L)).isEmpty();
    }

    @Test
    void askingLocksNoRow() {
        accounts.current(ANNA);

        assertThat(registration.lockedUsers).isEmpty();
    }
}
