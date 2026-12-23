package io.github.samitovaekaterina.ilp.reference.repository;

import io.github.samitovaekaterina.ilp.reference.model.FlagReason;
import java.util.List;
import org.springframework.data.repository.Repository;

/** The reasons of flags in the database. */
public interface FlagReasonRepository extends Repository<FlagReason, Long> {

    List<FlagReason> findAll();
}
