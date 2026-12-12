package io.github.samitovaekaterina.ilp.users.repository;

import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;
import io.github.samitovaekaterina.ilp.users.model.OneTimeLink;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The links from letters in the database. */
public interface OneTimeLinkRepository extends Repository<OneTimeLink, Long> {

    OneTimeLink save(OneTimeLink link);

    // The row is locked until the end of the operation: of two requests with one link only the first finds it unused.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<OneTimeLink> findByTokenHash(String tokenHash);

    // Without the lock: only to look at the link, nothing is changed.
    Optional<OneTimeLink> readByTokenHash(String tokenHash);

    // Only the number: the link itself is read later, under its lock, and must not be remembered from here.
    @Query("select l.appUser.id from OneTimeLink l where l.tokenHash = :tokenHash")
    Optional<Long> findUserIdByTokenHash(@Param("tokenHash") String tokenHash);

    // No row is deleted: an earlier link is closed by the same mark a used one gets.
    @Modifying
    @Query("update OneTimeLink l set l.usedAt = :moment"
            + " where l.appUser = :user and l.purpose = :purpose and l.usedAt is null")
    int closeUnused(
            @Param("user") AppUser user, @Param("purpose") LinkPurpose purpose, @Param("moment") Instant moment);
}
