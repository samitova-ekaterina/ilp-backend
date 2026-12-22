package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.ParsingRun;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** The runs of parsing in the database. */
public interface ParsingRunRepository extends Repository<ParsingRun, Long> {

    ParsingRun save(ParsingRun run);

    Optional<ParsingRun> findById(Long id);
}
