package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.SupportMaterial;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** The supporting materials of exercises in the database. */
public interface SupportMaterialRepository extends Repository<SupportMaterial, Long> {

    SupportMaterial save(SupportMaterial supportMaterial);

    Optional<SupportMaterial> findById(Long id);
}
