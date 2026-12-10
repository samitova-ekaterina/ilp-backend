package io.github.samitovaekaterina.ilp.common.security;

import java.util.Optional;

/** Tells what a session of an account should hold now. The part of the application that keeps the accounts answers. */
public interface AccountsOfSessions {

    /** The person with the roles of this moment and the mark of the present sign-in data; empty without the account. */
    Optional<SessionStart> current(Long userId);
}
