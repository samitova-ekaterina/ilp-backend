package io.github.samitovaekaterina.ilp.groups.service;

import java.time.Instant;

/** What a teacher sees about one own group; the invitation is null when it is revoked. */
public record OwnGroup(String id, String name, String studyLanguage, Instant createdAt, CurrentInvitation invitation) {}
