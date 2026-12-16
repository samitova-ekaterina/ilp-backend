package io.github.samitovaekaterina.ilp.groups.service;

import java.time.Instant;
import java.util.List;

/** What a teacher sees about one own group; the invitation is null when it is revoked. */
public record OwnGroup(
        String id,
        String name,
        String studyLanguage,
        Instant createdAt,
        CurrentInvitation invitation,
        List<Member> members) {}
