package io.github.samitovaekaterina.ilp.common.security;

import java.util.Optional;

/** Tells the mark of the password an account has now. The part of the application that keeps the accounts answers. */
public interface PasswordMarks {

    /** Empty when there is no such account any more. */
    Optional<String> currentOf(Long userId);
}
