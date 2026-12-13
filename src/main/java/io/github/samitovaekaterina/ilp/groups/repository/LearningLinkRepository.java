package io.github.samitovaekaterina.ilp.groups.repository;

import io.github.samitovaekaterina.ilp.groups.model.LearningLink;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The learning links in the database. */
public interface LearningLinkRepository extends Repository<LearningLink, Long> {

    LearningLink save(LearningLink link);

    boolean existsByPublicCode(String publicCode);

    /** The open link of the learner with the teacher in the language first, then the closed ones, the latest first. */
    // Only the numbers: the link itself is read later, under its lock, and must not be remembered from here.
    @Query("""
            select l.id from LearningLink l
             where l.learnerUserId = :learnerId
               and l.teacherUserId = :teacherId
               and l.studyLanguageId = :languageId
             order by l.endedAt desc nulls first, l.id desc
            """)
    List<Long> findIdsOf(
            @Param("learnerId") Long learnerId,
            @Param("teacherId") Long teacherId,
            @Param("languageId") Long languageId);

    @Query("select l.id from LearningLink l where l.publicCode = :publicCode")
    Optional<Long> findIdByPublicCode(@Param("publicCode") String publicCode);

    List<LearningLink> findByIdIn(Collection<Long> ids);

    List<LearningLink> findByLearnerUserIdAndEndedAtIsNullOrderByStartedAtAscIdAsc(Long learnerUserId);

    // The row is locked until the end of the operation: whoever changes the link next waits and reads it anew.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from LearningLink l where l.id = :id")
    Optional<LearningLink> lockById(@Param("id") Long id);
}
