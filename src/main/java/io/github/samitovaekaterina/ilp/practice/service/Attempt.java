package io.github.samitovaekaterina.ilp.practice.service;

import java.time.Instant;

/** A task given to a learner to answer, with the value that stands for it in addresses. */
public record Attempt(String publicCode, Instant issuedAt, ShownTask task) {}
