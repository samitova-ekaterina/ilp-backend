package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.ExerciseRow;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Lists the exercises that parsing found. */
@Service
public class MaterialExercises {

    private final ParsedMaterials materials;

    private final ExerciseRepository exercises;

    MaterialExercises(ParsedMaterials materials, ExerciseRepository exercises) {
        this.materials = materials;
        this.exercises = exercises;
    }

    /**
     * Lists the exercises of a material of the user in the order of the document. Refuses a material that is not the
     * user's own and one that is not parsed.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<ExerciseRow> ownExercises(Long userId, String publicCode) {
        Long runId = materials.own(userId, publicCode).run().id();
        return List.copyOf(exercises.findInDocumentOrder(runId));
    }
}
