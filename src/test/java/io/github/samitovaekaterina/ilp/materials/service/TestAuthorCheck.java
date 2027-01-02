package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.materials.TestLibrary;
import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseHeading;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseRow;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseStatus;
import io.github.samitovaekaterina.ilp.materials.model.Flag;
import io.github.samitovaekaterina.ilp.materials.model.FlagRow;
import io.github.samitovaekaterina.ilp.materials.model.LevelCount;
import io.github.samitovaekaterina.ilp.materials.model.Material;
import io.github.samitovaekaterina.ilp.materials.model.MaterialRow;
import io.github.samitovaekaterina.ilp.materials.model.ReasonCount;
import io.github.samitovaekaterina.ilp.materials.model.SharedBodyRow;
import io.github.samitovaekaterina.ilp.materials.model.StudyTaskRow;
import io.github.samitovaekaterina.ilp.materials.model.Task;
import io.github.samitovaekaterina.ilp.materials.model.TaskBodyRow;
import io.github.samitovaekaterina.ilp.materials.model.TaskNumbers;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseRepository;
import io.github.samitovaekaterina.ilp.materials.repository.FlagRepository;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import io.github.samitovaekaterina.ilp.materials.repository.TaskRepository;
import io.github.samitovaekaterina.ilp.reference.model.ExerciseType;
import io.github.samitovaekaterina.ilp.reference.model.FlagReason;
import io.github.samitovaekaterina.ilp.reference.repository.ExerciseTypeRepository;
import io.github.samitovaekaterina.ilp.reference.repository.FlagReasonRepository;
import io.github.samitovaekaterina.ilp.reference.service.BodyValidator;
import io.github.samitovaekaterina.ilp.reference.service.ExerciseTypeService;
import io.github.samitovaekaterina.ilp.reference.service.FlagReasonService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

/** One exercise of one user with its tasks and flags, held in memory: for fast tests of what its author changes. */
public final class TestAuthorCheck {

    public static final long OWNER = TestLibrary.OWNER;

    public static final String EXERCISE = "EEEEEEEEEE";

    public static final Instant NOW = Instant.parse("2027-01-02T08:00:00Z");

    public static final Instant PLACED = Instant.parse("2026-12-01T10:15:30Z");

    public static final Map<String, Object> SCHEMA = Map.of(
            "$schema",
            "https://json-schema.org/draft/2020-12/schema",
            "type",
            "object",
            "properties",
            Map.of(
                    "body",
                    Map.of(
                            "type",
                            "object",
                            "required",
                            List.of("parts"),
                            "properties",
                            Map.of(
                                    "parts",
                                    Map.of(
                                            "type",
                                            "array",
                                            "items",
                                            Map.of(
                                                    "type",
                                                    "object",
                                                    "required",
                                                    List.of("id", "key", "isExample"),
                                                    "properties",
                                                    Map.of(
                                                            "position",
                                                            Map.of("type", "integer", "minimum", 0),
                                                            "key",
                                                            Map.of("type", "array", "minItems", 1))))))));

    public static final Map<String, Object> BANK = Map.of(
            "bank",
            List.of(
                    Map.of("id", "w1", "text", "boots"),
                    Map.of("id", "w2", "text", "slippers"),
                    Map.of("id", "w3", "text", "scarf")));

    private static final long ID_OF_THE_MATERIAL = 1;

    private static final long ID_OF_THE_EXERCISE = 2;

    private static final long ID_OF_THE_TASK = 3;

    private static final List<String> TYPES = List.of("gap_bank", "single_choice");

    private static final List<String> REASONS =
            List.of("multiple_answers", "key_not_matched", "type_not_recognized", "enter_manually", "text_in_image");

    public final TestClock clock = new TestClock(NOW);

    /** What is asked for, in the order of asking: the lock must come between the number and the rows. */
    public final List<String> steps = new ArrayList<>();

    /** What is read to place new flags of the author. */
    public final List<String> readsForNewFlags = new ArrayList<>();

    public final List<Flag> flags = new ArrayList<>();

    public Exercise exercise;

    public Task task;

    public ExerciseRow row;

    /** Set by a test: the rows are gone when the lock is got. */
    public boolean isGoneUnderTheLock;

    /** An exercise with a bank of words and one task with the body. */
    public TestAuthorCheck(Map<String, Object> body) {
        exerciseOf("gap_bank", body);
        clock.onEachReading(() -> steps.add("time"));
    }

    /** Puts an exercise of the type in the place of the first one; null means a type that is not recognised. */
    public void exerciseOf(String type, Map<String, Object> body) {
        exercise = new Exercise(
                null, type == null ? null : idOf(TYPES, type), new ExerciseHeading(null, null, ""), BANK, 4, EXERCISE);
        ReflectionTestUtils.setField(exercise, "id", ID_OF_THE_EXERCISE);
        task = new Task(exercise, 1, "She wears ___ and ___.", body, 5, 1);
        ReflectionTestUtils.setField(task, "id", ID_OF_THE_TASK);
        row = new ExerciseRow(ID_OF_THE_EXERCISE, EXERCISE, null, null, null, 4, ExerciseStatus.DRAFT, false, type, 0);
    }

    public Flag flagOnTask(String reason, String place, String originalValue) {
        return added(Flag.onTask(task, place, originalValue, idOf(REASONS, reason), nextCode(), PLACED));
    }

    public Flag flagOnExercise(String reason) {
        return added(Flag.onExercise(exercise, null, idOf(REASONS, reason), nextCode(), PLACED));
    }

    public static String reasonOf(Flag flag) {
        return REASONS.get(flag.getFlagReasonId().intValue());
    }

    public PlaceConfirmation confirmation() {
        return new PlaceConfirmation(new Materials(), new Flags(), reasons(), clock);
    }

    public AnswerCorrection correction() {
        return new AnswerCorrection(
                new Materials(),
                new Exercises(),
                new Tasks(),
                new Flags(),
                new CorrectionRules(
                        new ExerciseTypeService(new Types()), reasons(), new BankAnswerRule(new BodyValidator())),
                new RandomCodes(new Random(1)),
                clock);
    }

    public ExerciseExclusion exclusion() {
        return new ExerciseExclusion(new Materials(), new Exercises(), clock);
    }

    public WholeExercises wholeExercises() {
        return new WholeExercises(new Exercises(), new Tasks());
    }

    private FlagReasonService reasons() {
        return new FlagReasonService(new Reasons());
    }

    private Flag added(Flag flag) {
        flags.add(flag);
        return flag;
    }

    private String nextCode() {
        return "FFFFFFFFF" + (flags.size() + 2);
    }

    private static long idOf(List<String> codes, String code) {
        return codes.indexOf(code);
    }

    private <T> Optional<T> own(Long userId, String step, T found) {
        steps.add(step);
        return userId == OWNER && !isGoneUnderTheLock ? Optional.ofNullable(found) : Optional.empty();
    }

    private static AssertionError notAsked() {
        return new AssertionError("The check of one exercise does not ask for this");
    }

    private final class Materials implements MaterialRepository {

        @Override
        public Optional<Material> lockById(Long id) {
            steps.add("lock " + id);
            return Optional.of(new Material() {});
        }

        @Override
        public Material save(Material material) {
            throw notAsked();
        }

        @Override
        public Optional<Material> findById(Long id) {
            throw notAsked();
        }

        @Override
        public boolean existsByPublicCode(String publicCode) {
            throw notAsked();
        }

        @Override
        public boolean existsByPublicCodeAndOwnerUserIdNot(String publicCode, Long ownerUserId) {
            throw notAsked();
        }

        @Override
        public Optional<MaterialRow> findOwnRow(String publicCode, Long ownerUserId) {
            throw notAsked();
        }

        @Override
        public List<MaterialRow> findOwnRows(
                Long ownerUserId, boolean inCourse, boolean outsideCourse, boolean descending, Pageable page) {
            throw notAsked();
        }

        @Override
        public long countOwn(Long ownerUserId, boolean inCourse, boolean outsideCourse) {
            throw notAsked();
        }

        @Override
        public List<LevelCount> countOwnByLevel(Long ownerUserId, boolean inCourse, boolean outsideCourse) {
            throw notAsked();
        }

        @Override
        public Optional<Long> findOwnId(String publicCode, Long ownerUserId) {
            throw notAsked();
        }
    }

    private final class Exercises implements ExerciseRepository {

        @Override
        public Optional<Long> findOwnMaterialId(String publicCode, Long ownerUserId) {
            steps.add("number");
            return ownerUserId == OWNER && EXERCISE.equals(publicCode)
                    ? Optional.of(ID_OF_THE_MATERIAL)
                    : Optional.empty();
        }

        @Override
        public Optional<ExerciseRow> findOwnRow(String publicCode, Long ownerUserId) {
            return own(ownerUserId, "row", EXERCISE.equals(publicCode) ? row : null);
        }

        @Override
        public SharedBodyRow findSharedBody(Long id) {
            return new SharedBodyRow(id, exercise.getSharedBody());
        }

        @Override
        public Exercise save(Exercise saved) {
            throw notAsked();
        }

        @Override
        public Optional<Exercise> findById(Long id) {
            throw notAsked();
        }

        @Override
        public long countReadyToApprove(Long runId) {
            throw notAsked();
        }

        @Override
        public List<ExerciseRow> findInDocumentOrder(Long runId) {
            throw notAsked();
        }

        @Override
        public List<SharedBodyRow> findSharedBodiesOfNoKnownType(Long runId) {
            throw notAsked();
        }

        @Override
        public Optional<Exercise> findOwn(String publicCode, Long ownerUserId) {
            return own(ownerUserId, "exercise", EXERCISE.equals(publicCode) ? exercise : null);
        }

        @Override
        public List<Exercise> findReadyToApprove(Long runId) {
            throw notAsked();
        }
    }

    private final class Tasks implements TaskRepository {

        @Override
        public Optional<Task> findOwn(String exerciseCode, int number, Long ownerUserId) {
            return own(ownerUserId, "task", EXERCISE.equals(exerciseCode) && number == 1 ? task : null);
        }

        @Override
        public List<TaskRow> findOfExercise(Long exerciseId) {
            return exerciseId == ID_OF_THE_EXERCISE
                    ? List.of(new TaskRow(exerciseId, 1, task.getText(), task.getBody(), task.getSourcePage()))
                    : List.of();
        }

        @Override
        public Task save(Task saved) {
            throw notAsked();
        }

        @Override
        public Optional<Task> findById(Long id) {
            throw notAsked();
        }

        @Override
        public TaskNumbers countTasks(Long runId) {
            throw notAsked();
        }

        @Override
        public List<TaskRow> findNotExcluded(Long runId) {
            throw notAsked();
        }

        @Override
        public List<TaskRow> findOfReadyExercises(Long runId) {
            throw notAsked();
        }

        @Override
        public List<TaskBodyRow> findForStudyInOrder(Collection<Long> courseIds, Collection<String> typeCodes) {
            throw notAsked();
        }

        @Override
        public Optional<StudyTaskRow> findForStudy(Long id, Collection<Long> courseIds, Collection<String> typeCodes) {
            throw notAsked();
        }
    }

    private final class Flags implements FlagRepository {

        private Flag byCode(String publicCode) {
            return flags.stream()
                    .filter(flag -> flag.getPublicCode().equals(publicCode))
                    .findFirst()
                    .orElse(null);
        }

        @Override
        public Optional<Long> findOwnMaterialId(String publicCode, Long ownerUserId) {
            steps.add("number");
            return ownerUserId == OWNER && byCode(publicCode) != null
                    ? Optional.of(ID_OF_THE_MATERIAL)
                    : Optional.empty();
        }

        @Override
        public Optional<Flag> findOwn(String publicCode, Long ownerUserId) {
            return own(ownerUserId, "flag", byCode(publicCode));
        }

        @Override
        public List<Flag> findOnTask(Long taskId) {
            return flags.stream()
                    .filter(flag -> flag.getTask() != null
                            && Objects.equals(flag.getTask().getId(), taskId))
                    .toList();
        }

        @Override
        public List<String> findTaken(Collection<String> publicCodes) {
            readsForNewFlags.add("codes");
            return publicCodes.stream().filter(code -> byCode(code) != null).toList();
        }

        @Override
        public Flag save(Flag flag) {
            return added(flag);
        }

        @Override
        public Optional<Flag> findById(Long id) {
            throw notAsked();
        }

        @Override
        public List<ReasonCount> countPlacesByReason(Long runId) {
            throw notAsked();
        }

        @Override
        public List<FlagRow> findShownOnExercises(Long runId) {
            throw notAsked();
        }

        @Override
        public List<FlagRow> findShownOnTasks(Long runId) {
            throw notAsked();
        }
    }

    private static final class Types implements ExerciseTypeRepository {

        @Override
        public Optional<ExerciseType> findById(Long id) {
            ExerciseType type = new ExerciseType() {};
            ReflectionTestUtils.setField(type, "code", TYPES.get(id.intValue()));
            ReflectionTestUtils.setField(type, "bodySchema", SCHEMA);
            return Optional.of(type);
        }

        @Override
        public List<ExerciseType> findAll() {
            throw notAsked();
        }
    }

    private final class Reasons implements FlagReasonRepository {

        @Override
        public Optional<FlagReason> findById(Long id) {
            return Optional.of(reason(id));
        }

        @Override
        public Optional<FlagReason> findByCode(String code) {
            readsForNewFlags.add("reason");
            return Optional.of(reason(idOf(REASONS, code)));
        }

        @Override
        public List<FlagReason> findAll() {
            throw notAsked();
        }

        private static FlagReason reason(long id) {
            FlagReason reason = new FlagReason() {};
            ReflectionTestUtils.setField(reason, "id", id);
            ReflectionTestUtils.setField(reason, "code", REASONS.get((int) id));
            return reason;
        }
    }
}
