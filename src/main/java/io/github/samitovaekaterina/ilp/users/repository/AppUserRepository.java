package io.github.samitovaekaterina.ilp.users.repository;

import io.github.samitovaekaterina.ilp.users.model.AppUser;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The accounts in the database. */
public interface AppUserRepository extends Repository<AppUser, Long> {

    AppUser save(AppUser user);

    Optional<AppUser> findByEmail(String email);

    Optional<AppUser> findById(Long id);

    List<AppUser> findByIdIn(Collection<Long> ids);

    // The row is locked until the end of the operation: whoever changes the account next waits and reads it anew.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from AppUser u where u.id = :id")
    Optional<AppUser> lockById(@Param("id") Long id);
}
