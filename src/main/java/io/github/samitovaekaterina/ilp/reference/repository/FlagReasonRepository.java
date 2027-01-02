package io.github.samitovaekaterina.ilp.reference.repository;

import io.github.samitovaekaterina.ilp.reference.model.FlagReason;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** The reasons of flags in the database. */
public interface FlagReasonRepository extends Repository<FlagReason, Long> {

    List<FlagReason> findAll();

    Optional<FlagReason> findById(Long id);

    Optional<FlagReason> findByCode(String code);
}
