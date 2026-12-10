package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.users.model.AppUser;

/** The mark of the sign-in data for a session: it changes whenever the stored password or the address does. */
final class SignInMark {

    private SignInMark() {}

    // A hash of the stored hash and the address: the stored hash itself is kept in one table only.
    static String of(String passwordHash, String email) {
        // An address cannot hold a line break, so two different pairs never give the same text here.
        return Sha256.hex(passwordHash + "\n" + email);
    }

    static String of(AppUser user) {
        return of(user.getPasswordHash(), user.getEmail());
    }
}
