package io.github.samitovaekaterina.ilp.common.security;

/**
 * What a new session begins with: who has signed in, and the mark of the password the person was let in by. The mark
 * is a text that changes whenever the password of the account does; it gives nothing of the password away.
 */
public record SessionStart(SignedInUser user, String passwordMark) {}
