package io.github.samitovaekaterina.ilp.groups.service;

import java.time.Instant;

/** The invitation of a group that is not revoked, also when its time has passed. */
public record CurrentInvitation(String code, Instant validUntil) {}
