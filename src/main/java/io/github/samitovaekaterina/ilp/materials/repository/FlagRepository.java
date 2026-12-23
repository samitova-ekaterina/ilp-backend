package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.Flag;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** The flags on parsed materials in the database. */
public interface FlagRepository extends Repository<Flag, Long> {

    Flag save(Flag flag);

    Optional<Flag> findById(Long id);
}
