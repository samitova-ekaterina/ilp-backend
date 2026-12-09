package io.github.samitovaekaterina.ilp.users;

import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.users.service.SignInService;

/** The sign-in service on stand-ins held in memory: for fast tests of the rules, without a database. */
public final class TestSignIn {

    /** The accounts, the count of attempts and the encoder are the stand-ins of the registration tests. */
    public final TestRegistration registration = new TestRegistration();

    public final TestClock clock = new TestClock(TestRegistration.NOW);

    public SignInService service() {
        return new SignInService(
                registration.attempts.counter(clock), registration.accounts(clock), registration.encoder, clock);
    }
}
