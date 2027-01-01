package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.ParsingRun;
import io.github.samitovaekaterina.ilp.materials.model.ShownRun;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The runs of parsing in the database. */
public interface ParsingRunRepository extends Repository<ParsingRun, Long> {

    ParsingRun save(ParsingRun run);

    Optional<ParsingRun> findById(Long id);

    /** Finds the completed run begun last of a material. The owner of the material is not asked about. */
    @Query("SELECT new io.github.samitovaekaterina.ilp.materials.model.ShownRun(r.id, r.pagesWithoutText)"
            + " FROM Material m JOIN ParsingRun r ON r.id = " + MaterialRepository.SHOWN_RUN
            + " WHERE m.publicCode = :publicCode")
    Optional<ShownRun> findShownRun(@Param("publicCode") String publicCode);
}
