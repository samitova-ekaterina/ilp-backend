package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseScale;
import io.github.samitovaekaterina.ilp.materials.model.Material;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseRepository;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseScaleRepository;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import io.github.samitovaekaterina.ilp.materials.repository.TaskRepository;
import io.github.samitovaekaterina.ilp.reference.service.ScaleInfo;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Approves the checked exercises of a material, all of them in one operation or none. */
@Service
public class MaterialApproval {

    static final String MODE = "mode";

    private final MaterialRepository materials;

    private final ParsedMaterials parsedMaterials;

    private final ExerciseRepository exercises;

    private final TaskRepository tasks;

    private final ExerciseScaleRepository links;

    private final ApprovalRules rules;

    public MaterialApproval(
            MaterialRepository materials,
            ParsedMaterials parsedMaterials,
            ExerciseRepository exercises,
            TaskRepository tasks,
            ExerciseScaleRepository links,
            ApprovalRules rules) {
        this.materials = materials;
        this.parsedMaterials = parsedMaterials;
        this.exercises = exercises;
        this.tasks = tasks;
        this.links = links;
        this.rules = rules;
    }

    /**
     * Approves the exercises of a material of the user that are ready, and writes their scales. The mode is the word
     * of the request, or null for all exercises. Refuses an unknown mode and a material that is not the user's own or
     * not parsed. For all exercises, refuses while a place is not checked, and tells how many are ready. In each mode
     * refuses when none is ready or one is damaged, and then approves nothing.
     */
    @Transactional
    public ApprovalNumbers approve(Long userId, String publicCode, String mode) {
        ApprovalMode asked = ApprovalMode.of(mode)
                .orElseThrow(() -> new InvalidInputException(List.of(new Violation(MODE, MaterialLibrary.UNKNOWN))));
        Long languageId = Optional.ofNullable(publicCode)
                .filter(RandomCodes::isPublicCode)
                .flatMap(code -> materials.findOwnId(code, userId))
                .flatMap(materials::lockById)
                .map(Material::getStudyLanguageId)
                .orElse(null);
        // Every refusal of the material itself is given here, in one way with the report and the lists.
        ParsedMaterial material = parsedMaterials.own(userId, publicCode);
        Long runId = material.run().id();
        long pending = material.row().pendingFlagCount();
        List<Exercise> ready = exercises.findReadyToApprove(runId);
        if (asked == ApprovalMode.ALL && pending > 0) {
            throw new RefusalException(
                    ErrorCode.PLACES_NOT_CHECKED,
                    Map.of("pendingFlagCount", pending, "readyExerciseCount", (long) ready.size()));
        }
        if (ready.isEmpty()) {
            throw new RefusalException(ErrorCode.NOTHING_TO_APPROVE);
        }
        Map<Long, List<TaskRow>> tasksOfExercise =
                tasks.findOfReadyExercises(runId).stream().collect(Collectors.groupingBy(TaskRow::exerciseRowId));
        Map<Long, Set<ScaleInfo>> scales = rules.scalesOf(ready, tasksOfExercise, languageId);
        for (Exercise exercise : ready) {
            exercise.approve();
            for (ScaleInfo scale : scales.get(exercise.getId())) {
                links.save(new ExerciseScale(exercise, scale.id()));
            }
        }
        return new ApprovalNumbers(material.row().approvedExerciseCount() + ready.size(), pending, 0);
    }
}
