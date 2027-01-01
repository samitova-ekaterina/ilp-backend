package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.MaterialRow;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseRepository;
import io.github.samitovaekaterina.ilp.materials.repository.FlagRepository;
import io.github.samitovaekaterina.ilp.materials.repository.TaskRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Makes the reports of parsing. */
@Service
public class ParsingReports {

    private final ParsedMaterials materials;

    private final TaskRepository tasks;

    private final FlagRepository flags;

    private final ExerciseRepository exercises;

    ParsingReports(
            ParsedMaterials materials, TaskRepository tasks, FlagRepository flags, ExerciseRepository exercises) {
        this.materials = materials;
        this.tasks = tasks;
        this.flags = flags;
        this.exercises = exercises;
    }

    /**
     * Gives the report of a material of the user, all its numbers from one snapshot of the database. Refuses a
     * material that is not the user's own and one that is not parsed.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ParsingReport ownReport(Long userId, String publicCode) {
        ParsedMaterial material = materials.own(userId, publicCode);
        MaterialRow row = material.row();
        Long runId = material.run().id();
        return new ParsingReport(
                row.publicCode(),
                row.name(),
                tasks.countTasks(runId),
                List.copyOf(flags.countPlacesByReason(runId)),
                List.copyOf(material.run().pagesWithoutText()),
                row.pendingFlagCount(),
                exercises.countReadyToApprove(runId),
                row.exerciseCount(),
                row.approvedExerciseCount(),
                row.canBeDeleted());
    }
}
