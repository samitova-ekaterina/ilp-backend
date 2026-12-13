package io.github.samitovaekaterina.ilp.groups.repository;

import io.github.samitovaekaterina.ilp.groups.model.GroupMembership;
import org.springframework.data.repository.Repository;

/** The memberships of learning links in groups in the database. */
public interface GroupMembershipRepository extends Repository<GroupMembership, Long> {

    GroupMembership save(GroupMembership membership);

    boolean existsByLearningLinkIdAndStudyGroupIdAndLeftAtIsNull(Long learningLinkId, Long studyGroupId);
}
