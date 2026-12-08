package io.github.samitovaekaterina.ilp.common.security;

/**
 * What a session holds: who has signed in, and the mark of the sign-in data the person was let in by. The mark is a
 * text that changes whenever the password or the e-mail address of the account does; it gives neither away.
 */
public record SessionStart(SignedInUser user, String signInMark) {}
