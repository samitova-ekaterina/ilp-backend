package io.github.samitovaekaterina.ilp.common.security;

import java.util.Optional;

/** Tells what a session of an account should hold now; the part of the application that keeps the accounts answers. */
public interface AccountsOfSessions {

    Optional<SessionStart> current(Long userId);
}
