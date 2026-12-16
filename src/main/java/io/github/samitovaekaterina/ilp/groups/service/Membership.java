package io.github.samitovaekaterina.ilp.groups.service;

import io.github.samitovaekaterina.ilp.common.security.SignedInUser;

/**
 * The group and the learning link after joining; created marks a new membership, newLearner a user who became a
 * learner.
 */
public record Membership(
        String groupId,
        String groupName,
        String teacherName,
        String learningLinkId,
        boolean created,
        SignedInUser newLearner) {}
