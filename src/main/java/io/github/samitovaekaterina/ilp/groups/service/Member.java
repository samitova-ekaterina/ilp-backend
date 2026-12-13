package io.github.samitovaekaterina.ilp.groups.service;

import java.time.Instant;

/** A learner in a group as the teacher sees it: by the learning link, without the e-mail address. */
public record Member(String id, String displayName, Instant joinedAt) {}
