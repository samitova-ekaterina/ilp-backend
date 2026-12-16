package io.github.samitovaekaterina.ilp.common.security;

/** The session a request came with, as the check of sessions let it in: its id and its sign-in mark. */
public record RequestSession(String id, String signInMark) {}
