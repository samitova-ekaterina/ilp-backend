package io.github.samitovaekaterina.ilp.groups.service;

import io.github.samitovaekaterina.ilp.common.security.SignedInUser;

/**
 * The group a person is in after joining and the learning link of the membership: created tells whether the membership
 * is new, and newLearner is the person with the role of a learner when joining gave the role, null otherwise.
 */
public record Membership(
        String groupId,
        String groupName,
        String teacherName,
        String learningLinkId,
        boolean created,
        SignedInUser newLearner) {}
