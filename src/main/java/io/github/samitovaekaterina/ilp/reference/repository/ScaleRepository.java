package io.github.samitovaekaterina.ilp.reference.repository;

import io.github.samitovaekaterina.ilp.reference.model.Scale;
import java.util.List;
import org.springframework.data.repository.Repository;

/** The skill scales in the database. */
public interface ScaleRepository extends Repository<Scale, Long> {

    List<Scale> findAll();
}
