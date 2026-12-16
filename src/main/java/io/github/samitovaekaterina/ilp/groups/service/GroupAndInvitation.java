package io.github.samitovaekaterina.ilp.groups.service;

import io.github.samitovaekaterina.ilp.groups.model.Invitation;
import io.github.samitovaekaterina.ilp.groups.model.StudyGroup;

/** A group with its invitation that is not revoked; null when every invitation of the group is revoked. */
record GroupAndInvitation(StudyGroup group, Invitation invitation) {}
