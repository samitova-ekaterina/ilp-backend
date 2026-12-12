package io.github.samitovaekaterina.ilp.reference.repository;

import io.github.samitovaekaterina.ilp.reference.model.PolicyVersion;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** The versions of the policy in the database. */
public interface PolicyVersionRepository extends Repository<PolicyVersion, Long> {

    // The latest of the versions in force on the day; of two with one date, the one added later.
    Optional<PolicyVersion> findFirstByEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(LocalDate day);
}
