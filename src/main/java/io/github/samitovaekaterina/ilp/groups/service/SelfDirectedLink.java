package io.github.samitovaekaterina.ilp.groups.service;

/** An open learning link of a learner without a teacher: the numbers of its row and of its course. */
public record SelfDirectedLink(Long linkId, Long courseId) {}
