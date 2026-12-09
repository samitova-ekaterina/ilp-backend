package io.github.samitovaekaterina.ilp.common.security;

/**
 * The session a request came with, as the check of sessions has let it in: its id and the mark of the sign-in data it
 * holds. A change asked for in it is saved only while the account still has the data of that mark.
 */
public record RequestSession(String id, String signInMark) {}
