package io.github.samitovaekaterina.ilp.users.service;

/** The mark of a password for a session: it changes whenever the stored hash of the password does. */
final class PasswordMark {

    private PasswordMark() {}

    // A hash of the stored hash: the stored hash itself is kept in one table only.
    static String of(String passwordHash) {
        return Sha256.hex(passwordHash);
    }
}
