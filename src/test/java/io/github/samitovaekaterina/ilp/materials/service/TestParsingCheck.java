package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.TestLibrary;
import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseRow;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseScale;
import io.github.samitovaekaterina.ilp.materials.model.Flag;
import io.github.samitovaekaterina.ilp.materials.model.FlagRow;
import io.github.samitovaekaterina.ilp.materials.model.MaterialRow;
import io.github.samitovaekaterina.ilp.materials.model.ParsingOutcome;
import io.github.samitovaekaterina.ilp.materials.model.ParsingRun;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import io.github.samitovaekaterina.ilp.materials.model.ReasonCount;
import io.github.samitovaekaterina.ilp.materials.model.SharedBodyRow;
import io.github.samitovaekaterina.ilp.materials.model.ShownRun;
import io.github.samitovaekaterina.ilp.materials.model.StudyTaskRow;
import io.github.samitovaekaterina.ilp.materials.model.Task;
import io.github.samitovaekaterina.ilp.materials.model.TaskBodyRow;
import io.github.samitovaekaterina.ilp.materials.model.TaskNumbers;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseRepository;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseScaleRepository;
import io.github.samitovaekaterina.ilp.materials.repository.FlagRepository;
import io.github.samitovaekaterina.ilp.materials.repository.ParsingRunRepository;
import io.github.samitovaekaterina.ilp.materials.repository.TaskRepository;
import io.github.samitovaekaterina.ilp.reference.repository.ExerciseTypeRepository;
import io.github.samitovaekaterina.ilp.reference.service.BodyValidator;
import io.github.samitovaekaterina.ilp.reference.service.ExerciseTypeService;
import io.github.samitovaekaterina.ilp.reference.service.ScaleService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** The check of parsing on numbers held in memory, for the one material of the library: for fast tests of its rules. */
public final class TestParsingCheck {

    public static final long RUN = 77;

    public final TestLibrary library = new TestLibrary();

    /** The run the material shows, or null for none. */
    public ShownRun run = new ShownRun(RUN, List.of());

    public TaskNumbers tasks = new TaskNumbers(0, 0, 0);

    public final List<ReasonCount> reasons = new ArrayList<>();

    public long ready;

    /** The exercises of the run in the order of the document. */
    public final List<ExerciseRow> exercises = new ArrayList<>();

    public final List<SharedBodyRow> sharedBodies = new ArrayList<>();

    public final List<TaskRow> taskRows = new ArrayList<>();

    public final List<FlagRow> flagsOnExercises = new ArrayList<>();

    public final List<FlagRow> flagsOnTasks = new ArrayList<>();

    /** The exercises an approval finds ready, and their tasks. */
    public final List<Exercise> readyExercises = new ArrayList<>();

    public final List<TaskRow> readyTasks = new ArrayList<>();

    /** The scales that an approval has written. */
    public final List<ExerciseScale> links = new ArrayList<>();

    /** Puts a material with the numbers into the library: exercises, places to check and approved exercises. */
    public void material(ProcessingStatus status, long exercises, long places, long approved, boolean canBeDeleted) {
        library.rows.put(
                TestLibrary.CODE,
                new MaterialRow(
                        TestLibrary.CODE,
                        "Unit 5",
                        "B1",
                        "en",
                        null,
                        status,
                        false,
                        ParsingOutcome.COMPLETED,
                        2048,
                        7,
                        TestLibrary.UPLOADED,
                        exercises,
                        places,
                        approved,
                        canBeDeleted));
    }

    public ParsingReports reports() {
        return new ParsingReports(materials(), new Tasks(), new Flags(), new Exercises());
    }

    public FlaggedPlaces places() {
        return new FlaggedPlaces(materials(), new Exercises(), new Tasks(), new Flags());
    }

    public MaterialExercises exercises() {
        return new MaterialExercises(materials(), new Exercises());
    }

    /** An approval by the given types and scales of the catalogue, with the real check of bodies. */
    public MaterialApproval approval(ExerciseTypeRepository types, ScaleService scales) {
        return new MaterialApproval(
                library.rowsOfTheOwner(),
                materials(),
                new Exercises(),
                new Tasks(),
                new Links(),
                new ApprovalRules(
                        new ExerciseTypeService(types),
                        new ExerciseBodies(new BodyValidator()),
                        new ScalesOfExercises(scales)));
    }

    private ParsedMaterials materials() {
        return new ParsedMaterials(library.library(), new Runs());
    }

    private static <T> List<T> ofTheRun(Long runId, List<T> rows) {
        return runId == RUN ? List.copyOf(rows) : List.of();
    }

    private final class Runs implements ParsingRunRepository {

        @Override
        public Optional<ShownRun> findShownRun(String publicCode) {
            return TestLibrary.CODE.equals(publicCode) ? Optional.ofNullable(run) : Optional.empty();
        }

        @Override
        public ParsingRun save(ParsingRun saved) {
            throw new AssertionError("The check of parsing saves no run");
        }

        @Override
        public Optional<ParsingRun> findById(Long id) {
            throw new AssertionError("The check of parsing reads no run by the number of its row");
        }
    }

    private final class Tasks implements TaskRepository {

        @Override
        public TaskNumbers countTasks(Long runId) {
            return runId == RUN ? tasks : null;
        }

        @Override
        public List<TaskRow> findNotExcluded(Long runId) {
            return ofTheRun(runId, taskRows);
        }

        @Override
        public Task save(Task task) {
            throw new AssertionError("The check of parsing saves no task");
        }

        @Override
        public Optional<Task> findById(Long id) {
            throw new AssertionError("The check of parsing reads no task by the number of its row");
        }

        @Override
        public List<TaskRow> findOfExercise(Long exerciseId) {
            throw new AssertionError("The check of parsing reads the tasks of the whole run");
        }

        @Override
        public Optional<Task> findOwn(String exerciseCode, int number, Long ownerUserId) {
            throw new AssertionError("The check of parsing changes no task");
        }

        @Override
        public List<TaskRow> findOfReadyExercises(Long runId) {
            library.questions.add("tasks");
            return ofTheRun(runId, readyTasks);
        }

        @Override
        public List<TaskBodyRow> findForStudyInOrder(Collection<Long> courseIds, Collection<String> typeCodes) {
            throw new AssertionError("The check of parsing chooses no task for a learner");
        }

        @Override
        public Optional<StudyTaskRow> findForStudy(Long id, Collection<Long> courseIds, Collection<String> typeCodes) {
            throw new AssertionError("The check of parsing chooses no task for a learner");
        }
    }

    private final class Flags implements FlagRepository {

        @Override
        public List<ReasonCount> countPlacesByReason(Long runId) {
            return ofTheRun(runId, reasons);
        }

        @Override
        public List<FlagRow> findShownOnExercises(Long runId) {
            return ofTheRun(runId, flagsOnExercises);
        }

        @Override
        public List<FlagRow> findShownOnTasks(Long runId) {
            return ofTheRun(runId, flagsOnTasks);
        }

        @Override
        public Flag save(Flag flag) {
            throw new AssertionError("The check of parsing saves no flag");
        }

        @Override
        public Optional<Flag> findById(Long id) {
            throw new AssertionError("The check of parsing reads no flag by the number of its row");
        }

        @Override
        public List<String> findTaken(Collection<String> publicCodes) {
            throw new AssertionError("The check of parsing makes no flag");
        }

        @Override
        public Optional<Long> findOwnMaterialId(String publicCode, Long ownerUserId) {
            throw new AssertionError("The check of parsing locks no material");
        }

        @Override
        public Optional<Flag> findOwn(String publicCode, Long ownerUserId) {
            throw new AssertionError("The check of parsing changes no flag");
        }

        @Override
        public List<Flag> findOnTask(Long taskId) {
            throw new AssertionError("The check of parsing changes no flag");
        }
    }

    private final class Exercises implements ExerciseRepository {

        @Override
        public long countReadyToApprove(Long runId) {
            return runId == RUN ? ready : -1;
        }

        @Override
        public List<ExerciseRow> findInDocumentOrder(Long runId) {
            return ofTheRun(runId, exercises);
        }

        @Override
        public List<SharedBodyRow> findSharedBodiesOfNoKnownType(Long runId) {
            return ofTheRun(runId, sharedBodies);
        }

        @Override
        public Exercise save(Exercise exercise) {
            throw new AssertionError("The check of parsing saves no exercise");
        }

        @Override
        public Optional<Exercise> findById(Long id) {
            throw new AssertionError("The check of parsing reads no exercise by the number of its row");
        }

        @Override
        public Optional<ExerciseRow> findOwnRow(String publicCode, Long ownerUserId) {
            throw new AssertionError("The check of parsing reads the exercises of the whole run");
        }

        @Override
        public SharedBodyRow findSharedBody(Long id) {
            throw new AssertionError("The check of parsing reads the exercises of the whole run");
        }

        @Override
        public Optional<Long> findOwnMaterialId(String publicCode, Long ownerUserId) {
            throw new AssertionError("The check of parsing locks no material");
        }

        @Override
        public Optional<Exercise> findOwn(String publicCode, Long ownerUserId) {
            throw new AssertionError("The check of parsing changes no exercise");
        }

        @Override
        public List<Exercise> findReadyToApprove(Long runId) {
            library.questions.add("ready");
            return ofTheRun(runId, readyExercises);
        }
    }

    private final class Links implements ExerciseScaleRepository {

        @Override
        public ExerciseScale save(ExerciseScale link) {
            links.add(link);
            return link;
        }

        @Override
        public Optional<ExerciseScale> findById(ExerciseScale.Key id) {
            throw new AssertionError("An approval reads no scale of an exercise");
        }

        @Override
        public List<ExerciseScale> findByIdExerciseIdIn(Collection<Long> exerciseIds) {
            throw new AssertionError("An approval reads no scale of an exercise");
        }
    }
}
