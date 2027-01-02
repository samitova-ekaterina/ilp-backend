package io.github.samitovaekaterina.ilp.materials.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseDependencyRepository;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseRepository;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseSupportMaterialRepository;
import io.github.samitovaekaterina.ilp.materials.repository.FlagRepository;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import io.github.samitovaekaterina.ilp.materials.repository.ParsingRunRepository;
import io.github.samitovaekaterina.ilp.materials.repository.SupportMaterialRepository;
import io.github.samitovaekaterina.ilp.materials.repository.TaskRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.Hibernate;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.type.format.jackson.Jackson3JsonFormatMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Every save and every reading here is a transaction of its own, so what is read comes from the database. */
class MaterialsMappingIT extends IntegrationTestBase {

    private static final Instant UPLOADED = Instant.parse("2026-12-01T08:30:00.123456Z");

    private static final Instant STARTED = Instant.parse("2026-12-01T08:30:05.000001Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RandomCodes codes;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private MaterialRepository materials;

    @Autowired
    private ParsingRunRepository runs;

    @Autowired
    private ExerciseRepository exercises;

    @Autowired
    private TaskRepository tasks;

    @Autowired
    private FlagRepository flags;

    @Autowired
    private SupportMaterialRepository supportMaterials;

    @Autowired
    private ExerciseSupportMaterialRepository exerciseSupportMaterials;

    @Autowired
    private ExerciseDependencyRepository dependencies;

    private TestUsers users;

    private Long ownerId;

    @BeforeEach
    void registerTheOwner() throws Exception {
        users = new TestUsers(mockMvc, "materials-mapping.test");
        users.teacher("owner");
        ownerId = users.idOf("owner");
    }

    // The database removes the materials of a removed user, and with them their runs, exercises, tasks and flags.
    @AfterEach
    void removeTheOwner() {
        users.removeAll();
    }

    @Test
    void aTaskBodyIsWrittenAndReadWithoutLoss() {
        Map<String, Object> anchor = new HashMap<>(Map.of("x", new BigDecimal("0.99999999999999999"), "y", 1));
        // A key without a value is not the same as no key.
        anchor.put("note", null);
        Map<String, Object> body = Map.of(
                "parts",
                List.of(
                        Map.of(
                                "id",
                                "g1",
                                "key",
                                List.of("boots", "a pair of boots"),
                                "position",
                                10,
                                "anchor",
                                anchor),
                        Map.of("id", "g2", "key", List.of(), "position", 9_007_199_254_740_993L, "isExample", true)),
                "text",
                "Žąsis said: \"it's 5 \\ 2\"\nЁж \uD83E\uDD94");

        Long id = tasks.save(new Task(savedExercise(), 1, "She wears ____.", body, 3, 2))
                .getId();

        assertThat(tasks.findById(id).orElseThrow().getBody()).isEqualTo(body);
        // An object of the database and not a text with JSON inside, so SQL can look into it.
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT body #>> '{parts,0,key,1}' FROM core.task WHERE id = ?", String.class, id))
                .isEqualTo("a pair of boots");
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT body #>> '{parts,0,anchor,x}' FROM core.task WHERE id = ?", String.class, id))
                .isEqualTo("0.99999999999999999");
    }

    @Test
    void aTaskSavedAgainWithoutAChangeIsNotWrittenOnceMore() {
        Map<String, Object> body = Map.of("whole", 5L, "share", 0.5, "power", new BigDecimal("1E+5"));
        Task task = tasks.save(new Task(savedExercise(), 1, "She wears ____.", body, 3, 2));
        // The number of the transaction that wrote the row last.
        String writtenBy = stored("xmin::text", "task", task.getId());

        tasks.save(task);

        assertThat(stored("xmin::text", "task", task.getId())).isEqualTo(writtenBy);
    }

    // For the database the body is one value: the change is noticed because the action puts a new one in.
    @Test
    void aBodyCorrectedByTheActionIsWrittenAtTheEndOfTheTransactionWithoutSaving() {
        Map<String, Object> found = Map.of(
                "parts",
                List.of(
                        Map.of("id", "g1", "key", List.of(), "isExample", false),
                        Map.of("id", "g2", "key", List.of("coat"), "isExample", false)));
        Map<String, Object> corrected = Map.of(
                "parts",
                List.of(
                        Map.of("id", "g1", "key", List.of("boots"), "isExample", false),
                        Map.of("id", "g2", "key", List.of("coat"), "isExample", false)));
        Task task = tasks.save(new Task(savedExercise(), 1, "She wears ____ and a ____.", found, 3, 2));
        TransactionTemplate oneTransaction = new TransactionTemplate(transactionManager);

        oneTransaction.executeWithoutResult(
                status -> tasks.findById(task.getId()).orElseThrow().correct(corrected));

        Task read = tasks.findById(task.getId()).orElseThrow();
        assertThat(read.getBody()).isEqualTo(corrected);
        assertThat(read.getText()).isEqualTo("She wears ____ and a ____.");
        assertThat(stored("body #>> '{parts,0,key,0}'", "task", task.getId())).isEqualTo("boots");

        String writtenBy = stored("xmin::text", "task", task.getId());
        oneTransaction.executeWithoutResult(
                status -> tasks.findById(task.getId()).orElseThrow().correct(corrected));
        assertThat(stored("xmin::text", "task", task.getId())).isEqualTo(writtenBy);
    }

    @Test
    void whatIsReadFromTheDatabaseCannotBeChangedInMemory() {
        Exercise exercise = exercises.save(new Exercise(
                savedRun(),
                null,
                new ExerciseHeading(null, null, "Do the exercise."),
                Map.of("bank", List.of("boots")),
                3,
                codes.publicCode()));
        Map<String, Object> body = Map.of("parts", List.of(Map.of("id", "g1")));
        Long id =
                tasks.save(new Task(exercise, 1, "She wears ____.", body, 3, 2)).getId();
        Long runId = exercise.getParsingRun().getId();
        fill("parsing_run", runId, "outcome = 'completed', finished_at = started_at, pages_without_text = '{2,3}'");

        List<?> parts = (List<?>) tasks.findById(id).orElseThrow().getBody().get("parts");
        List<?> bank = (List<?>) exercises
                .findById(exercise.getId())
                .orElseThrow()
                .getSharedBody()
                .get("bank");
        List<Integer> pages = runs.findById(runId).orElseThrow().getPagesWithoutText();

        assertThat(pages).containsExactly(2, 3);
        assertThatThrownBy(parts::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(bank::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(pages::clear).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void jsonColumnsAreReadAndWrittenByTheSameJacksonAsTheApi() {
        // Both lines of Jackson lie on the classpath, and without the setting Hibernate would take the older one.
        assertThat(entityManagerFactory
                        .unwrap(SessionFactoryImplementor.class)
                        .getSessionFactoryOptions()
                        .getJsonFormatMapper())
                .isInstanceOf(Jackson3JsonFormatMapper.class);
    }

    @Test
    void everyStatusOfAMaterialIsStoredAsItsWordAndReadBack() {
        for (ProcessingStatus status : ProcessingStatus.values()) {
            Material material = newMaterial();
            // The class has no way to set just any status, so the test sets the field directly.
            ReflectionTestUtils.setField(material, "processingStatus", status);

            Long id = materials.save(material).getId();

            assertThat(stored("processing_status", "material", id)).isEqualTo(status.getWord());
            assertThat(materials.findById(id).orElseThrow().getProcessingStatus())
                    .isEqualTo(status);
        }
    }

    @Test
    void everyOutcomeOfARunIsStoredAsItsWordAndReadBack() {
        Material material = savedMaterial();
        for (ParsingOutcome outcome : ParsingOutcome.values()) {
            ParsingRun run = new ParsingRun(material, STARTED);
            ReflectionTestUtils.setField(run, "outcome", outcome);
            // The database asks for the list of pages exactly when a run is completed.
            List<Integer> pages = outcome == ParsingOutcome.COMPLETED ? List.of(7, 2) : null;
            ReflectionTestUtils.setField(run, "pagesWithoutText", pages);

            Long id = runs.save(run).getId();

            assertThat(stored("outcome", "parsing_run", id)).isEqualTo(outcome.getWord());
            ParsingRun read = runs.findById(id).orElseThrow();
            assertThat(read.getOutcome()).isEqualTo(outcome);
            assertThat(read.getPagesWithoutText()).isEqualTo(pages);
        }
    }

    @Test
    void aNewMaterialWaitsForParsingAndKeepsEverythingItWasUploadedWith() {
        MaterialFile file = new MaterialFile("materials/one.pdf", 52_428_800, 30, true);
        String code = codes.publicCode();
        Long level = idOf("cefr_level", "name", "B1");
        Long language = idOf("language", "code", "en");

        Long id = materials
                .save(new Material(ownerId, "Unit 1", file, language, level, code, UPLOADED))
                .getId();

        Material read = materials.findById(id).orElseThrow();
        assertThat(read.getOwnerUserId()).isEqualTo(ownerId);
        assertThat(read.getName()).isEqualTo("Unit 1");
        assertThat(read.getFile()).isEqualTo(file);
        assertThat(read.getStudyLanguageId()).isEqualTo(language);
        assertThat(read.getCefrLevelId()).isEqualTo(level);
        assertThat(read.getPublicCode()).isEqualTo(code);
        assertThat(read.getUploadedAt()).isEqualTo(UPLOADED);
        assertThat(read.getRightsConfirmedAt()).isEqualTo(UPLOADED);
        assertThat(read.getProcessingStatus()).isEqualTo(ProcessingStatus.PROCESSING);
        assertThat(read.getCourseId()).isNull();
        assertThat(read.getArchivedAt()).isNull();
    }

    @Test
    void aMaterialForOneselfLiesInACourse() {
        Long course = asOwner()
                .queryForObject(
                        "INSERT INTO core.course (owner_user_id, name, created_at) VALUES (?, 'English', now())"
                                + " RETURNING id",
                        Long.class,
                        ownerId);
        Material material = newMaterial();
        material.placeInCourse(course);

        Long id = materials.save(material).getId();

        assertThat(materials.findById(id).orElseThrow().getCourseId()).isEqualTo(course);
    }

    @Test
    void aNewRunHasStartedAndHasNoOutcomeYet() {
        Material material = savedMaterial();

        ParsingRun read = runs.findById(
                        runs.save(new ParsingRun(material, STARTED)).getId())
                .orElseThrow();

        assertThat(read.getMaterial()).isEqualTo(material);
        assertThat(read.getStartedAt()).isEqualTo(STARTED);
        assertThat(read.getFinishedAt()).isNull();
        assertThat(read.getOutcome()).isNull();
        assertThat(read.getPagesWithoutText()).isNull();
    }

    @Test
    void aNewExerciseIsADraftWithEverythingTheDocumentGives() {
        ParsingRun run = savedRun();
        Long type = idOf("exercise_type", "code", "gap_bank");
        ExerciseHeading heading = new ExerciseHeading("3a", "At the shop", "Complete the sentences.");
        Map<String, Object> bank = Map.of("bank", List.of(Map.of("id", "w1", "text", "scarf")));
        String code = codes.publicCode();

        Exercise read = exercises
                .findById(exercises
                        .save(new Exercise(run, type, heading, bank, 12, code))
                        .getId())
                .orElseThrow();

        assertThat(read.getParsingRun()).isEqualTo(run);
        assertThat(read.getExerciseTypeId()).isEqualTo(type);
        assertThat(read.getHeading()).isEqualTo(heading);
        assertThat(read.getSharedBody()).isEqualTo(bank);
        assertThat(read.getSourcePage()).isEqualTo(12);
        assertThat(read.getPublicCode()).isEqualTo(code);
        assertThat(read.getStatus()).isEqualTo(ExerciseStatus.DRAFT);
        assertThat(read.getExcludedAt()).isNull();
        assertThat(read.getArchivedAt()).isNull();
    }

    @Test
    void anExerciseMayHaveNoTypeNoNumberNoTitleAndNoSharedBody() {
        ExerciseHeading heading = new ExerciseHeading(null, null, "Do the exercise.");

        Exercise read = exercises
                .findById(exercises
                        .save(new Exercise(savedRun(), null, heading, null, 1, codes.publicCode()))
                        .getId())
                .orElseThrow();

        assertThat(read.getExerciseTypeId()).isNull();
        assertThat(read.getHeading()).isEqualTo(heading);
        assertThat(read.getSharedBody()).isNull();
        // No JSON at all, and not the value null of JSON: the database tells the two apart.
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT shared_body IS NULL FROM core.exercise WHERE id = ?",
                                Boolean.class,
                                read.getId()))
                .isTrue();
    }

    @Test
    void aTaskKeepsItsPlaceInTheExerciseAndInTheDocument() {
        Exercise exercise = savedExercise();

        Task read = tasks.findById(tasks.save(new Task(exercise, 4, "She wears ____.", Map.of(), 3, 2))
                        .getId())
                .orElseThrow();

        assertThat(read.getExercise()).isEqualTo(exercise);
        assertThat(read.getNumberInExercise()).isEqualTo(4);
        assertThat(read.getText()).isEqualTo("She wears ____.");
        assertThat(read.getSourcePage()).isEqualTo(3);
        assertThat(read.getPositionOnPage()).isEqualTo(2);
    }

    @Test
    void parsingPlacesAFlagOnATaskOrOnAnExercise() {
        Exercise exercise = savedExercise();
        Task task = tasks.save(new Task(exercise, 1, "She wears ____.", Map.of(), 3, 2));
        Long reason = idOf("flag_reason", "code", "key_not_matched");
        String codeOfFirst = codes.publicCode();
        String codeOfSecond = codes.publicCode();

        Flag onTask = flags.findById(
                        flags.save(Flag.onTask(task, "g1", "Polite and smart sons", reason, codeOfFirst, STARTED))
                                .getId())
                .orElseThrow();
        Flag onExercise = flags.findById(
                        flags.save(Flag.onExercise(exercise, "12. boots", reason, codeOfSecond, UPLOADED))
                                .getId())
                .orElseThrow();

        assertThat(onTask.getTask()).isEqualTo(task);
        assertThat(onTask.getExercise()).isNull();
        assertThat(onTask.getPlaceInTask()).isEqualTo("g1");
        assertThat(onTask.getOriginalValue()).isEqualTo("Polite and smart sons");
        assertThat(onTask.getFlagReasonId()).isEqualTo(reason);
        assertThat(onTask.getPublicCode()).isEqualTo(codeOfFirst);
        assertThat(onTask.getPlacedAt()).isEqualTo(STARTED);
        assertThat(onExercise.getExercise()).isEqualTo(exercise);
        assertThat(onExercise.getTask()).isNull();
        assertThat(onExercise.getPlaceInTask()).isNull();
        assertThat(onExercise.getOriginalValue()).isEqualTo("12. boots");
        assertThat(flags.findTaken(List.of(codeOfFirst, codes.publicCode(), codeOfSecond)))
                .containsExactlyInAnyOrder(codeOfFirst, codeOfSecond);
        assertThat(onExercise.getFlagReasonId()).isEqualTo(reason);
        assertThat(onExercise.getPublicCode()).isEqualTo(codeOfSecond);
        assertThat(onExercise.getPlacedAt()).isEqualTo(UPLOADED);
        assertPlacedByParsingAndOpen(onTask);
        assertPlacedByParsingAndOpen(onExercise);
    }

    @Test
    void everyValueIsWrittenToItsOwnColumn() {
        // The rows are read past the classes: a class that mixes up two columns reads its own mistake back unchanged.
        ParsingRun run = savedRun();
        Long material = run.getMaterial().getId();
        ExerciseHeading heading = new ExerciseHeading("3a", "At the shop", "Complete the sentences.");
        Exercise exercise = exercises.save(new Exercise(run, null, heading, null, 12, codes.publicCode()));
        Task task = tasks.save(new Task(exercise, 4, "She wears ____.", Map.of(), 3, 2));
        Long reason = idOf("flag_reason", "code", "key_not_matched");
        Flag onTask = flags.save(Flag.onTask(task, "g1", "Polite and smart sons", reason, codes.publicCode(), STARTED));
        Flag onExercise = flags.save(Flag.onExercise(exercise, "12. boots", reason, codes.publicCode(), STARTED));

        assertThat(stored("file_location", "material", material)).isEqualTo("materials/one.pdf");
        assertThat(stored("file_size_bytes", "material", material)).isEqualTo("1000");
        assertThat(stored("page_count", "material", material)).isEqualTo("3");
        assertThat(stored("number_in_document", "exercise", exercise.getId())).isEqualTo("3a");
        assertThat(stored("title", "exercise", exercise.getId())).isEqualTo("At the shop");
        assertThat(stored("instruction_text", "exercise", exercise.getId())).isEqualTo("Complete the sentences.");
        assertThat(stored("source_page", "exercise", exercise.getId())).isEqualTo("12");
        assertThat(stored("number_in_exercise", "task", task.getId())).isEqualTo("4");
        assertThat(stored("source_page", "task", task.getId())).isEqualTo("3");
        assertThat(stored("position_on_page", "task", task.getId())).isEqualTo("2");
        assertThat(stored("place_in_task", "flag", onTask.getId())).isEqualTo("g1");
        assertThat(stored("original_value", "flag", onTask.getId())).isEqualTo("Polite and smart sons");
        assertThat(stored("task_id", "flag", onTask.getId()))
                .isEqualTo(task.getId().toString());
        assertThat(stored("exercise_id", "flag", onTask.getId())).isNull();
        assertThat(stored("original_value", "flag", onExercise.getId())).isEqualTo("12. boots");
        assertThat(stored("place_in_task", "flag", onExercise.getId())).isNull();
    }

    @Test
    void everyMomentIsReadFromItsOwnColumn() {
        Task task = tasks.save(new Task(savedExercise(), 1, "She wears ____.", Map.of(), 3, 2));
        Exercise exercise = exercises.findById(task.getExercise().getId()).orElseThrow();
        ParsingRun run = runs.findById(exercise.getParsingRun().getId()).orElseThrow();
        Long material = run.getMaterial().getId();
        Long reason = idOf("flag_reason", "code", "key_not_matched");
        Long flag = flags.save(Flag.onTask(task, null, null, reason, codes.publicCode(), STARTED))
                .getId();
        // Every column gets a value of its own, so a class that reads its neighbour is seen.
        fill(
                "material",
                material,
                "archived_at = '2026-12-02T01:00:00Z', rights_confirmed_at = '2026-12-02T00:00:00Z'");
        fill("parsing_run", run.getId(), "finished_at = '2026-12-02T02:00:00Z'");
        fill(
                "exercise",
                exercise.getId(),
                "excluded_at = '2026-12-02T03:00:00Z', archived_at = '2026-12-02T04:00:00Z'");
        fill("flag", flag, "closed_at = '2026-12-02T05:00:00Z', status = 'corrected', placed_by_user_id = " + ownerId);

        Material readMaterial = materials.findById(material).orElseThrow();
        assertThat(readMaterial.getArchivedAt()).isEqualTo("2026-12-02T01:00:00Z");
        assertThat(readMaterial.getRightsConfirmedAt()).isEqualTo("2026-12-02T00:00:00Z");
        assertThat(readMaterial.getUploadedAt()).isEqualTo(UPLOADED);
        assertThat(runs.findById(run.getId()).orElseThrow().getFinishedAt()).isEqualTo("2026-12-02T02:00:00Z");
        Exercise readExercise = exercises.findById(exercise.getId()).orElseThrow();
        assertThat(readExercise.getExcludedAt()).isEqualTo("2026-12-02T03:00:00Z");
        assertThat(readExercise.getArchivedAt()).isEqualTo("2026-12-02T04:00:00Z");
        Flag readFlag = flags.findById(flag).orElseThrow();
        assertThat(readFlag.getClosedAt()).isEqualTo("2026-12-02T05:00:00Z");
        assertThat(readFlag.getStatus()).isEqualTo(FlagStatus.CORRECTED);
        assertThat(readFlag.getPlacedByUserId()).isEqualTo(ownerId);
    }

    @Test
    void aSupportingMaterialIsATextALinkOrAMarkThatItWasNotFound() {
        ParsingRun run = savedRun();

        SupportMaterial text = readAnew(SupportMaterial.text(run, "Stephanie's Story", "Once upon a time...", 5));
        SupportMaterial link = readAnew(SupportMaterial.link(run, SupportKind.VIDEO, null, "https://video.test/1", 6));
        SupportMaterial missing = readAnew(SupportMaterial.missing(run, SupportKind.AUDIO, "Track 7"));
        SupportMaterial audio =
                readAnew(SupportMaterial.link(run, SupportKind.AUDIO, "Track 8", "https://audio.test/8", 7));

        assertThat(audio.getKind()).isEqualTo(SupportKind.AUDIO);
        assertThat(audio.getTitle()).isEqualTo("Track 8");
        assertThat(audio.getAddress()).isEqualTo("https://audio.test/8");
        assertThat(text.getParsingRun()).isEqualTo(run);
        assertThat(text.getKind()).isEqualTo(SupportKind.TEXT);
        assertThat(text.getOrigin()).isEqualTo(SupportOrigin.DOCUMENT);
        assertThat(text.getTitle()).isEqualTo("Stephanie's Story");
        assertThat(text.getContentText()).isEqualTo("Once upon a time...");
        assertThat(text.getAddress()).isNull();
        assertThat(text.getSourcePage()).isEqualTo(5);
        assertThat(link.getParsingRun()).isEqualTo(run);
        assertThat(link.getKind()).isEqualTo(SupportKind.VIDEO);
        assertThat(link.getOrigin()).isEqualTo(SupportOrigin.DOCUMENT);
        assertThat(link.getTitle()).isNull();
        assertThat(link.getContentText()).isNull();
        assertThat(link.getAddress()).isEqualTo("https://video.test/1");
        assertThat(link.getSourcePage()).isEqualTo(6);
        assertThat(missing.getParsingRun()).isEqualTo(run);
        assertThat(missing.getKind()).isEqualTo(SupportKind.AUDIO);
        assertThat(missing.getOrigin()).isEqualTo(SupportOrigin.MISSING);
        assertThat(missing.getTitle()).isEqualTo("Track 7");
        assertThat(missing.getContentText()).isNull();
        assertThat(missing.getAddress()).isNull();
        assertThat(missing.getSourcePage()).isNull();
    }

    @Test
    void anExerciseRestsOnASupportingMaterialOfItsOwnRun() {
        ParsingRun run = savedRun();
        Exercise exercise = savedExerciseOf(run);
        SupportMaterial text = supportMaterials.save(SupportMaterial.text(run, null, "Once upon a time...", 5));

        ExerciseSupportMaterial saved = exerciseSupportMaterials.save(new ExerciseSupportMaterial(exercise, text));

        ExerciseSupportMaterial read =
                exerciseSupportMaterials.findById(saved.getId()).orElseThrow();
        assertThat(read.getExercise()).isEqualTo(exercise);
        assertThat(read.getSupportMaterial()).isEqualTo(text);
        assertThat(read.getParsingRun()).isEqualTo(run);
        assertThat(read).isEqualTo(saved).hasSameHashCodeAs(saved);
        assertThat(saved.isNew()).isFalse();
        assertThat(read.isNew()).isFalse();
    }

    @Test
    void theStandInObjectOfALinkIsComparedWithoutLoadingTheRow() {
        ParsingRun run = savedRun();
        Exercise exercise = savedExerciseOf(run);
        SupportMaterial text = supportMaterials.save(SupportMaterial.text(run, null, "Once upon a time...", 5));
        ExerciseSupportMaterial saved = exerciseSupportMaterials.save(new ExerciseSupportMaterial(exercise, text));
        ExerciseSupportMaterial fresh = new ExerciseSupportMaterial(exercise, text);

        // Outside a transaction the row cannot be loaded, so a comparison that needs it would fail.
        ExerciseSupportMaterial standIn = new TransactionTemplate(transactionManager)
                .execute(status -> entityManager.getReference(ExerciseSupportMaterial.class, saved.getId()));

        assertThat(standIn).isEqualTo(saved).hasSameHashCodeAs(saved).isNotEqualTo(fresh);
        assertThat(saved).isEqualTo(standIn);
        assertThat(fresh).isNotEqualTo(standIn);
        assertThat(Hibernate.isInitialized(standIn)).isFalse();
    }

    @Test
    void theSameLinkSavedTwiceIsRejectedAndNotTakenForAnOldOne() {
        ParsingRun run = savedRun();
        Exercise exercise = savedExerciseOf(run);
        SupportMaterial text = supportMaterials.save(SupportMaterial.text(run, null, "Once upon a time...", 5));
        exerciseSupportMaterials.save(new ExerciseSupportMaterial(exercise, text));
        ExerciseSupportMaterial again = new ExerciseSupportMaterial(exercise, text);

        assertThatThrownBy(() -> exerciseSupportMaterials.save(again))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("pk_exercise_support_material");
    }

    @Test
    void aLinkIsNotMadeOfARowThatIsNotSaved() {
        ParsingRun run = savedRun();
        Exercise exercise = savedExerciseOf(run);
        SupportMaterial savedText = supportMaterials.save(SupportMaterial.text(run, null, "Once upon a time...", 5));
        SupportMaterial newText = SupportMaterial.text(run, null, "And they lived happily...", 6);
        Exercise newExercise = new Exercise(run, null, exercise.getHeading(), null, 3, "NOTSAVED");

        assertThatThrownBy(() -> new ExerciseSupportMaterial(newExercise, savedText))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("The exercise is not saved");
        assertThatThrownBy(() -> new ExerciseSupportMaterial(exercise, newText))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("The supporting material is not saved");
    }

    @Test
    void anExerciseMayRelyOnAnotherOneOfItsRun() {
        ParsingRun run = savedRun();
        Exercise first = savedExerciseOf(run);
        Exercise second = savedExerciseOf(run);

        ExerciseDependency read = dependencies
                .findById(
                        dependencies.save(new ExerciseDependency(second, first)).getId())
                .orElseThrow();

        assertThat(read.getDependentExercise()).isEqualTo(second);
        assertThat(read.getPrerequisiteExercise()).isEqualTo(first);
        assertThat(read.getParsingRun()).isEqualTo(run);
    }

    @Test
    void aLinkAcrossTwoRunsIsRejected() {
        Exercise exercise = savedExercise();
        ParsingRun anotherRun = savedRun();
        SupportMaterial foreignText =
                supportMaterials.save(SupportMaterial.text(anotherRun, null, "Once upon a time...", 5));
        ExerciseSupportMaterial link = new ExerciseSupportMaterial(exercise, foreignText);
        ExerciseDependency dependency = new ExerciseDependency(exercise, savedExerciseOf(anotherRun));

        assertThatThrownBy(() -> exerciseSupportMaterials.save(link))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_exercise_support_material__support_material");
        assertThatThrownBy(() -> dependencies.save(dependency))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_exercise_dependency__prerequisite_exercise");
    }

    @Test
    void aParentIsNotReadUntilItIsAskedFor() {
        Task task = tasks.save(new Task(savedExercise(), 1, "She wears ____.", Map.of(), 3, 2));

        Task read = tasks.findById(task.getId()).orElseThrow();

        assertThat(Hibernate.isInitialized(read.getExercise())).isFalse();
        // The number is in the row of the task itself, so asking for it reads nothing either.
        assertThat(read.getExercise().getId()).isEqualTo(task.getExercise().getId());
        assertThat(Hibernate.isInitialized(read.getExercise())).isFalse();
    }

    private static void assertPlacedByParsingAndOpen(Flag flag) {
        assertThat(flag.getStatus()).isEqualTo(FlagStatus.PENDING);
        assertThat(flag.getPlacedByUserId()).isNull();
        assertThat(flag.getClosedAt()).isNull();
    }

    private Material newMaterial() {
        return new Material(
                ownerId,
                "Unit 1",
                new MaterialFile("materials/one.pdf", 1_000, 3, true),
                idOf("language", "code", "en"),
                idOf("cefr_level", "name", "A2"),
                codes.publicCode(),
                UPLOADED);
    }

    private Material savedMaterial() {
        return materials.save(newMaterial());
    }

    private ParsingRun savedRun() {
        return runs.save(new ParsingRun(savedMaterial(), STARTED));
    }

    private Exercise savedExercise() {
        return savedExerciseOf(savedRun());
    }

    private Exercise savedExerciseOf(ParsingRun run) {
        ExerciseHeading heading = new ExerciseHeading("1", null, "Complete the sentences.");
        return exercises.save(new Exercise(run, null, heading, null, 3, codes.publicCode()));
    }

    private SupportMaterial readAnew(SupportMaterial supportMaterial) {
        return supportMaterials
                .findById(supportMaterials.save(supportMaterial).getId())
                .orElseThrow();
    }

    private static void fill(String table, Long id, String columns) {
        asOwner().update("UPDATE core." + table + " SET " + columns + " WHERE id = ?", id);
    }

    private static String stored(String column, String table, Long id) {
        return asOwner().queryForObject("SELECT " + column + " FROM core." + table + " WHERE id = ?", String.class, id);
    }

    private static Long idOf(String table, String column, String value) {
        return asOwner()
                .queryForObject("SELECT id FROM core." + table + " WHERE " + column + " = ?", Long.class, value);
    }
}
