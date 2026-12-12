package io.github.samitovaekaterina.ilp.users.repository;

import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import io.github.samitovaekaterina.ilp.users.model.FailedAttempt;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The counts of failed attempts in the database. */
public interface FailedAttemptRepository extends Repository<FailedAttempt, Long> {

    // The row is locked until the end of the operation: requests that come at once count one after another.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<FailedAttempt> findByKindAndSubjectHash(AttemptKind kind, String subjectHash);

    FailedAttempt save(FailedAttempt attempt);

    // Allowed for this table by a decision of the project: a successful sign-in removes the count of the address.
    @Modifying
    @Query("delete from FailedAttempt a where a.kind = :kind and a.subjectHash = :subjectHash")
    int deleteByKindAndSubjectHash(@Param("kind") AttemptKind kind, @Param("subjectHash") String subjectHash);

    // Allowed by the same decision: rows without failures for a day are removed.
    @Modifying
    @Query("delete from FailedAttempt a where a.lastFailureAt < :moment")
    int deleteOlderThan(@Param("moment") Instant moment);
}
