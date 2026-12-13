package io.github.samitovaekaterina.ilp.groups.repository;

import io.github.samitovaekaterina.ilp.groups.model.GroupMembership;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The memberships of learning links in groups in the database. */
public interface GroupMembershipRepository extends Repository<GroupMembership, Long> {

    GroupMembership save(GroupMembership membership);

    boolean existsByLearningLinkIdAndStudyGroupIdAndLeftAtIsNull(Long learningLinkId, Long studyGroupId);

    Optional<GroupMembership> findByLearningLinkIdAndStudyGroupIdAndLeftAtIsNull(
            Long learningLinkId, Long studyGroupId);

    boolean existsByLearningLinkIdAndLeftAtIsNull(Long learningLinkId);

    List<GroupMembership> findByStudyGroupIdAndLeftAtIsNullOrderByJoinedAtAscIdAsc(Long studyGroupId);

    List<GroupMembership> findByLearningLinkIdInAndLeftAtIsNullOrderByJoinedAtAscIdAsc(
            Collection<Long> learningLinkIds);

    // One query for all the groups of a teacher, not one per group; a group without members is not in the answer.
    @Query("""
            select new io.github.samitovaekaterina.ilp.groups.repository.MemberCount(m.studyGroupId, count(m))
              from GroupMembership m
             where m.studyGroupId in :studyGroupIds and m.leftAt is null
             group by m.studyGroupId
            """)
    List<MemberCount> countMembersOf(@Param("studyGroupIds") Collection<Long> studyGroupIds);
}
