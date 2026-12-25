package io.github.samitovaekaterina.ilp.reference.repository;

import io.github.samitovaekaterina.ilp.reference.model.CefrLevel;
import java.util.List;
import org.springframework.data.repository.Repository;

/** The levels of language proficiency in the database. */
public interface CefrLevelRepository extends Repository<CefrLevel, Long> {

    List<CefrLevel> findAllByOrderBySortOrderAsc();
}
