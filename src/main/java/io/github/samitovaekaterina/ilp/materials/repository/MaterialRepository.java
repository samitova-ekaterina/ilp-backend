package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.Material;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** The materials in the database. */
public interface MaterialRepository extends Repository<Material, Long> {

    Material save(Material material);

    Optional<Material> findById(Long id);

    boolean existsByPublicCode(String publicCode);
}
