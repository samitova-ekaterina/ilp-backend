package io.github.samitovaekaterina.ilp.users.repository;

import io.github.samitovaekaterina.ilp.users.model.AppUser;
import org.springframework.data.repository.Repository;

public interface AppUserRepository extends Repository<AppUser, Long> {

    AppUser save(AppUser user);
}
