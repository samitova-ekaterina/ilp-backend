package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.Set;

/** What the session remembers about an account. The roles are collected here, at the moment the person signs in. */
final class SignedInUsers {

    private SignedInUsers() {}

    static SignedInUser of(AppUser user) {
        return new SignedInUser(user.getId(), user.getEmail(), Set.of(user.isTeaches() ? Role.TEACHER : Role.LEARNER));
    }
}
