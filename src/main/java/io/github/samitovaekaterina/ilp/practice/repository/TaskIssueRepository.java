package io.github.samitovaekaterina.ilp.practice.repository;

import io.github.samitovaekaterina.ilp.practice.model.TaskIssue;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The issued tasks in the database. */
public interface TaskIssueRepository extends Repository<TaskIssue, Long> {

    TaskIssue save(TaskIssue issue);

    boolean existsByPublicCode(String publicCode);

    Optional<TaskIssue> findByLearnerUserIdAndClosedAtIsNull(Long learnerUserId);

    // Only the number: the issue itself is read later, under its lock, and must not be remembered from here.
    @Query("SELECT i.id FROM TaskIssue i WHERE i.learnerUserId = :learnerUserId AND i.closedAt IS NULL")
    Optional<Long> findIdOfTheOpen(@Param("learnerUserId") Long learnerUserId);

    // The row is locked until the end of the operation: whoever closes the issue next waits and reads it anew.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM TaskIssue i WHERE i.id = :id")
    Optional<TaskIssue> lockById(@Param("id") Long id);
}
