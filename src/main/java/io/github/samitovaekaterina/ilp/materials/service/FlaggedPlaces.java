package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.ExerciseRow;
import io.github.samitovaekaterina.ilp.materials.model.FlagRow;
import io.github.samitovaekaterina.ilp.materials.model.SharedBodyRow;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseRepository;
import io.github.samitovaekaterina.ilp.materials.repository.FlagRepository;
import io.github.samitovaekaterina.ilp.materials.repository.TaskRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Lists the places that parsing flagged. */
@Service
public class FlaggedPlaces {

    // A flag on the whole exercise goes first, then the flags on its tasks; in a task they follow the parts of its
    // body.
    private static final Comparator<FlaggedPlace> IN_ORDER = Comparator.comparingInt(FlaggedPlaces::taskNumber)
            .thenComparingInt(FlaggedPlaces::partNumber)
            .thenComparing(place -> place.flag().rowId());

    private final ParsedMaterials materials;

    private final ExerciseRepository exercises;

    private final TaskRepository tasks;

    private final FlagRepository flags;

    FlaggedPlaces(ParsedMaterials materials, ExerciseRepository exercises, TaskRepository tasks, FlagRepository flags) {
        this.materials = materials;
        this.exercises = exercises;
        this.tasks = tasks;
        this.flags = flags;
    }

    /**
     * Lists the places of a material of the user, all from one snapshot of the database. Refuses a material that is
     * not the user's own and one that is not parsed.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PlacesToCheck ownPlaces(Long userId, String publicCode) {
        ParsedMaterial material = materials.own(userId, publicCode);
        Long runId = material.run().id();
        return new PlacesToCheck(
                material.row().pendingFlagCount(), exercises.countReadyToApprove(runId), placesOf(runId));
    }

    private List<FlaggedPlace> placesOf(Long runId) {
        Map<Long, List<FlagRow>> flagsOfExercise = Stream.concat(
                        flags.findShownOnExercises(runId).stream(), flags.findShownOnTasks(runId).stream())
                .collect(Collectors.groupingBy(FlagRow::exerciseRowId));
        Map<Long, List<TaskRow>> tasksOfExercise =
                tasks.findNotExcluded(runId).stream().collect(Collectors.groupingBy(TaskRow::exerciseRowId));
        // Not a map collected from the rows: a collector refuses a shared part that is null.
        Map<Long, SharedBodyRow> sharedBodies = exercises.findSharedBodiesOfNoKnownType(runId).stream()
                .collect(Collectors.toMap(SharedBodyRow::exerciseRowId, row -> row));
        List<FlaggedPlace> places = new ArrayList<>();
        for (ExerciseRow exercise : exercises.findInDocumentOrder(runId)) {
            List<TaskRow> its = tasksOfExercise.getOrDefault(exercise.rowId(), List.of());
            SharedBodyRow shared = sharedBodies.get(exercise.rowId());
            ExerciseContent content = shared == null ? null : new ExerciseContent(shared.sharedBody(), its);
            flagsOfExercise.getOrDefault(exercise.rowId(), List.of()).stream()
                    .map(flag -> place(flag, exercise, its, content))
                    .sorted(IN_ORDER)
                    .forEach(places::add);
        }
        return List.copyOf(places);
    }

    private static FlaggedPlace place(
            FlagRow flag, ExerciseRow exercise, List<TaskRow> tasks, ExerciseContent content) {
        boolean onTask = flag.taskNumber() != null;
        TaskRow task = onTask ? taskOf(flag, tasks) : null;
        PlaceState state =
                new PlaceState(flag.reason(), onTask, flag.status(), exercise.type() != null, exercise.status());
        boolean showsAll = !onTask && FlagRepository.TYPE_NOT_RECOGNIZED.equals(flag.reason());
        return new FlaggedPlace(flag, exercise, task, PlaceActions.of(state), showsAll ? content : null);
    }

    private static TaskRow taskOf(FlagRow flag, List<TaskRow> tasks) {
        return tasks.stream()
                .filter(task -> flag.taskNumber().equals(task.number()))
                .findFirst()
                .orElseThrow();
    }

    private static int taskNumber(FlaggedPlace place) {
        return place.task() == null ? 0 : place.task().number();
    }

    // A place in no part of the body, or in one the body does not have, is the last of its task.
    private static int partNumber(FlaggedPlace place) {
        if (place.task() == null || !(place.task().body().get("parts") instanceof List<?> parts)) {
            return 0;
        }
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i) instanceof Map<?, ?> part
                    && part.get("id") instanceof String id
                    && id.equals(place.flag().placeInTask())) {
                return i;
            }
        }
        return parts.size();
    }
}
