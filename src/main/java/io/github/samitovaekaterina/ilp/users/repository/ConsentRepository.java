package io.github.samitovaekaterina.ilp.users.repository;

import io.github.samitovaekaterina.ilp.users.model.Consent;
import org.springframework.data.repository.Repository;

public interface ConsentRepository extends Repository<Consent, Long> {

    Consent save(Consent consent);
}
