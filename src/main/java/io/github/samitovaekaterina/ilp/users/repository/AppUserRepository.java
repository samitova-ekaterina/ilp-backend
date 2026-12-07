package io.github.samitovaekaterina.ilp.users.repository;

import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface AppUserRepository extends Repository<AppUser, Long> {

    AppUser save(AppUser user);

    Optional<AppUser> findByEmail(String email);

    Optional<AppUser> findById(Long id);
}
