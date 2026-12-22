package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.ExerciseSupportMaterial;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** The links of exercises to their supporting materials in the database. */
public interface ExerciseSupportMaterialRepository
        extends Repository<ExerciseSupportMaterial, ExerciseSupportMaterial.Key> {

    ExerciseSupportMaterial save(ExerciseSupportMaterial link);

    Optional<ExerciseSupportMaterial> findById(ExerciseSupportMaterial.Key id);
}
