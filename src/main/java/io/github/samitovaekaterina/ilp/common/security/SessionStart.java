package io.github.samitovaekaterina.ilp.common.security;

/** What a session holds: the signed-in user and a mark that changes with the password or the e-mail address. */
public record SessionStart(SignedInUser user, String signInMark) {}
