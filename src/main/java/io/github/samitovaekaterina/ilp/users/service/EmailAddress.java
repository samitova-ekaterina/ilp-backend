package io.github.samitovaekaterina.ilp.users.service;

import java.util.Locale;

/** The one form an e-mail address is stored and looked up in. */
public final class EmailAddress {

    private EmailAddress() {}

    // Lower case by the rules that do not depend on the language of the server, and without spaces around.
    public static String normalize(String typed) {
        return typed.strip().toLowerCase(Locale.ROOT);
    }
}
