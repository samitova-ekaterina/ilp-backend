package io.github.samitovaekaterina.ilp.common.security;

import java.util.Locale;

/** The roles of a signed-in person; one account may hold both. */
public enum Role {
    TEACHER,
    LEARNER;

    // The word the API uses for the role, the same as in the registration form.
    public String word() {
        return name().toLowerCase(Locale.ROOT);
    }

    // Spring Security tells a role from other rights by this prefix.
    public String authority() {
        return "ROLE_" + name();
    }
}
