package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.EnumSet;
import java.util.Set;

/**
 * What the session remembers about an account. The roles are collected here: at sign-in and at every change that
 * gives the person a role.
 */
final class SignedInUsers {

    private SignedInUsers() {}

    static SignedInUser of(AppUser user) {
        Set<Role> roles = EnumSet.noneOf(Role.class);
        // By the marks of the account, not by the role chosen at registration: one account may hold both roles.
        if (user.isLearns()) {
            roles.add(Role.LEARNER);
        }
        if (user.isTeaches()) {
            roles.add(Role.TEACHER);
        }
        return new SignedInUser(user.getId(), user.getEmail(), roles);
    }

    /**
     * What a session of the account begins with. The hash and the address are the ones the person was let in by, not
     * the ones read from the account afterwards: a password or an address replaced in the meantime ends this session.
     */
    static SessionStart start(AppUser user, String hashOfThePassword) {
        return new SessionStart(of(user), SignInMark.of(hashOfThePassword, user.getEmail()));
    }

    /** What a session of the account holds with the data the account has now. */
    static SessionStart current(AppUser user) {
        return start(user, user.getPasswordHash());
    }
}
