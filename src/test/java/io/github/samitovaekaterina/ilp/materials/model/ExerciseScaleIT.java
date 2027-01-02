package io.github.samitovaekaterina.ilp.materials.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED;
import static org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ;
import static org.springframework.transaction.TransactionDefinition.ISOLATION_SERIALIZABLE;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestLocks;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseRepository;
import io.github.samitovaekaterina.ilp.materials.repository.ExerciseScaleRepository;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import io.github.samitovaekaterina.ilp.materials.repository.ParsingRunRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The scales of an exercise as the application writes them, and the rule the database keeps at the end of a transaction. */
class ExerciseScaleIT extends IntegrationTestBase {

    private static final Instant MOMENT = Instant.parse("2026-12-01T08:30:00Z");

    private static final String APPROVED = "UPDATE core.exercise SET status = 'approved' WHERE id = ?1";
    private static final String WITH_ANOTHER_NUMBER = "UPDATE core.exercise SET id = DEFAULT WHERE id = ?1";
    private static final String WITHOUT_THE_SCALE =
            "DELETE FROM core.exercise_scale WHERE exercise_id = ?1 AND scale_id = ?2";

    // The checks put off to the end of a transaction run at this command, and the transaction stays open after them.
    private static final String CHECK_NOW = "SET CONSTRAINTS ALL IMMEDIATE";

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
    private ExerciseScaleRepository exerciseScales;

    private TestUsers users;

    private TestLocks locks;

    private TransactionTemplate oneTransaction;

    private ParsingRun run;

    private Long grammar;

    private Long writing;

    @BeforeEach
    void registerTheOwnerOfAMaterial() throws Exception {
        users = new TestUsers(mockMvc, "exercise-scale.test");
        users.teacher("owner");
        locks = new TestLocks(transactionManager);
        oneTransaction = new TransactionTemplate(transactionManager);
        Material material = materials.save(new Material(
                users.idOf("owner"),
                "Unit 1",
                new MaterialFile("materials/one.pdf", 1_000, 3, true),
                idOf("language", "code", "en"),
                idOf("cefr_level", "name", "A2"),
                codes.publicCode(),
                MOMENT));
        run = runs.save(new ParsingRun(material, MOMENT));
        grammar = idOf("scale", "code", "grammar");
        writing = idOf("scale", "code", "writing");
    }

    // The threads first: one left waiting would keep its rows locked. The database removes the materials of a removed
    // user, and with them their exercises and the scales of those, the approved ones too.
    @AfterEach
    void stopTheThreadsAndRemoveTheOwner() {
        locks.close();
        users.removeAll();
    }

    @Test
    void aScaleOfAnExerciseIsWrittenAndReadWithoutReadingTheExercise() {
        Exercise exercise = aDraft();

        ExerciseScale saved = exerciseScales.save(new ExerciseScale(exercise, grammar));

        ExerciseScale read = exerciseScales.findById(saved.getId()).orElseThrow();
        assertThat(read.getScaleId()).isEqualTo(grammar);
        assertThat(read.getId()).isEqualTo(new ExerciseScale.Key(exercise.getId(), grammar));
        assertThat(Hibernate.isInitialized(read.getExercise())).isFalse();
        assertThat(read.getExercise().getId()).isEqualTo(exercise.getId());
        assertThat(read).isEqualTo(saved).hasSameHashCodeAs(saved);
        assertThat(saved.isNew()).isFalse();
        assertThat(read.isNew()).isFalse();
        assertThat(stored(exercise)).containsExactly("grammar");
    }

    @Test
    void theScalesOfManyExercisesAreReadInOneQuery() {
        Exercise first = aDraft();
        Exercise second = aDraft();
        Exercise without = aDraft();
        exerciseScales.save(new ExerciseScale(first, grammar));
        exerciseScales.save(new ExerciseScale(first, writing));
        exerciseScales.save(new ExerciseScale(second, writing));
        exerciseScales.save(new ExerciseScale(aDraft(), grammar));
        List<Long> asked = List.of(first.getId(), second.getId(), without.getId());

        long queriesOfThree = queriesOf(() -> exerciseScales.findByIdExerciseIdIn(asked));
        long queriesOfOne = queriesOf(() -> exerciseScales.findByIdExerciseIdIn(List.of(first.getId())));

        assertThat(exerciseScales.findByIdExerciseIdIn(asked))
                .extracting(ExerciseScale::getId)
                .containsExactlyInAnyOrder(
                        new ExerciseScale.Key(first.getId(), grammar),
                        new ExerciseScale.Key(first.getId(), writing),
                        new ExerciseScale.Key(second.getId(), writing));
        assertThat(queriesOfThree).isEqualTo(queriesOfOne).isEqualTo(1);
    }

    @Test
    void theSameScaleGivenTwiceIsRejectedAndNotTakenForAnOldOne() {
        Exercise exercise = aDraft();
        exerciseScales.save(new ExerciseScale(exercise, grammar));
        ExerciseScale again = new ExerciseScale(exercise, grammar);

        assertThatThrownBy(() -> exerciseScales.save(again))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("pk_exercise_scale");
        assertThat(stored(exercise)).containsExactly("grammar");
    }

    @Test
    void theStandInObjectOfAScaleOfAnExerciseIsComparedWithoutLoadingTheRow() {
        Exercise exercise = aDraft();
        ExerciseScale saved = exerciseScales.save(new ExerciseScale(exercise, grammar));
        ExerciseScale fresh = new ExerciseScale(exercise, grammar);

        // Outside a transaction the row cannot be loaded, so a comparison that needs it would fail.
        ExerciseScale standIn =
                oneTransaction.execute(status -> entityManager.getReference(ExerciseScale.class, saved.getId()));

        assertThat(standIn).isEqualTo(saved).hasSameHashCodeAs(saved).isNotEqualTo(fresh);
        assertThat(saved).isEqualTo(standIn);
        assertThat(fresh).isNotEqualTo(standIn);
        assertThat(Hibernate.isInitialized(standIn)).isFalse();
    }

    @Test
    void anExerciseIsApprovedInOneTransactionWithItsScalesWrittenAfterTheStatus() {
        Exercise exercise = aDraft();

        oneTransaction.executeWithoutResult(status -> {
            change(APPROVED, exercise.getId());
            exerciseScales.save(new ExerciseScale(exercise, grammar));
            exerciseScales.save(new ExerciseScale(exercise, writing));
        });

        assertThat(statusOf(exercise)).isEqualTo("approved");
        assertThat(stored(exercise)).containsExactly("grammar", "writing");
    }

    // As the application approves: the order in which the status and the scales are written is chosen by Hibernate.
    @Test
    void anExerciseIsApprovedByTheActionTogetherWithItsScales() {
        Exercise exercise = aDraftWithAType();

        oneTransaction.executeWithoutResult(status -> {
            Exercise read = exercises.findById(exercise.getId()).orElseThrow();
            read.approve();
            exerciseScales.save(new ExerciseScale(read, grammar));
            exerciseScales.save(new ExerciseScale(read, writing));
        });

        assertThat(statusOf(exercise)).isEqualTo("approved");
        assertThat(stored(exercise)).containsExactly("grammar", "writing");
    }

    @Test
    void anExerciseApprovedByTheActionWithoutAScaleIsRefusedAndStaysADraft() {
        Exercise exercise = aDraftWithAType();

        assertRefusedByTheRule(() -> oneTransaction.executeWithoutResult(
                status -> exercises.findById(exercise.getId()).orElseThrow().approve()));

        assertThat(statusOf(exercise)).isEqualTo("draft");
    }

    @Test
    void anExerciseApprovedWithoutAScaleIsRefusedAtTheEndOfTheTransactionAndStaysADraft() {
        Exercise exercise = aDraft();
        String[] insideTheTransaction = new String[1];

        assertRefusedByTheRule(() -> oneTransaction.executeWithoutResult(status -> {
            change(APPROVED, exercise.getId());
            // The statement itself is accepted: the refusal comes only when the transaction ends.
            insideTheTransaction[0] = (String) entityManager
                    .createNativeQuery("SELECT status FROM core.exercise WHERE id = ?1")
                    .setParameter(1, exercise.getId())
                    .getSingleResult();
        }));

        assertThat(insideTheTransaction[0]).isEqualTo("approved");
        assertThat(statusOf(exercise)).isEqualTo("draft");
    }

    @Test
    void anExerciseApprovedWithoutAScaleIsRefusedThoughItGetsAnotherNumberInTheSameTransaction() {
        Exercise exercise = aDraft();

        // The application may write the number too; under the new number the rule still finds the exercise.
        assertRefusedByTheRule(() -> oneTransaction.executeWithoutResult(status -> {
            change(APPROVED, exercise.getId());
            change(WITH_ANOTHER_NUMBER, exercise.getId());
        }));

        assertThat(statusOf(exercise)).isEqualTo("draft");
    }

    @Test
    void theLastScaleOfAnApprovedExerciseIsNotTakenAwayAndOneOfTwoIs() {
        Exercise exercise = anApprovedOneWith(grammar, writing);

        oneTransaction.executeWithoutResult(status -> change(WITHOUT_THE_SCALE, exercise.getId(), writing));
        assertRefusedByTheRule(() ->
                oneTransaction.executeWithoutResult(status -> change(WITHOUT_THE_SCALE, exercise.getId(), grammar)));

        assertThat(statusOf(exercise)).isEqualTo("approved");
        assertThat(stored(exercise)).containsExactly("grammar");
    }

    @Test
    void theOnlyScaleOfAnApprovedExerciseIsReplacedByAnotherInOneTransaction() {
        Exercise exercise = anApprovedOneWith(grammar);

        // After the first statement the exercise has no scale; the rule waits for the end of the transaction.
        oneTransaction.executeWithoutResult(status -> {
            change(WITHOUT_THE_SCALE, exercise.getId(), grammar);
            exerciseScales.save(new ExerciseScale(exercise, writing));
        });

        assertThat(stored(exercise)).containsExactly("writing");
    }

    @Test
    void aTransactionThatKeepsTheDataAsItWasAtItsStartIsNotJudgedButRefused() {
        Exercise approved = anApprovedOneWith(grammar, writing);
        Exercise draft = aDraft();
        exerciseScales.save(new ExerciseScale(draft, grammar));

        // Such a transaction would not see what another one has just removed, and the lock of the row would not help.
        for (int isolation : List.of(ISOLATION_REPEATABLE_READ, ISOLATION_SERIALIZABLE)) {
            TransactionTemplate strict = new TransactionTemplate(transactionManager);
            strict.setIsolationLevel(isolation);

            assertNotJudged(
                    () -> strict.executeWithoutResult(status -> change(WITHOUT_THE_SCALE, approved.getId(), writing)));
            assertNotJudged(() -> strict.executeWithoutResult(status -> change(APPROVED, draft.getId())));
            // Nor the scale of a draft: another transaction may have approved it meanwhile.
            assertNotJudged(
                    () -> strict.executeWithoutResult(status -> change(WITHOUT_THE_SCALE, draft.getId(), grammar)));
        }

        assertThat(stored(approved)).containsExactly("grammar", "writing");
        assertThat(statusOf(draft)).isEqualTo("draft");
        assertThat(stored(draft)).containsExactly("grammar");
    }

    @Test
    void anExerciseIsRemovedWithItsScalesInAnyTransaction() {
        for (int isolation : List.of(ISOLATION_READ_COMMITTED, ISOLATION_REPEATABLE_READ, ISOLATION_SERIALIZABLE)) {
            Exercise exercise = anApprovedOneWith(grammar, writing);
            TransactionTemplate any = new TransactionTemplate(transactionManager);
            any.setIsolationLevel(isolation);

            // No exercise is left to judge, so there is nothing an old picture of the data could hide.
            any.executeWithoutResult(status -> change("DELETE FROM core.exercise WHERE id = ?1", exercise.getId()));

            assertThat(exercises.findById(exercise.getId())).isEmpty();
            assertThat(stored(exercise)).isEmpty();
        }
    }

    @Test
    void twoTransactionsThatEachTakeAwayOneOfTheTwoScalesOfAnApprovedExerciseDoNotBothSucceed() throws Exception {
        Exercise exercise = anApprovedOneWith(grammar, writing);
        // The first is judged while its transaction is still open: it keeps the row of the exercise locked from then
        // on.
        Future<?> first = locks.holdTheRowAfter(() -> {
            change(WITHOUT_THE_SCALE, exercise.getId(), grammar);
            change(CHECK_NOW);
        });

        Future<?> second = locks.meanwhile(() ->
                oneTransaction.executeWithoutResult(status -> change(WITHOUT_THE_SCALE, exercise.getId(), writing)));

        // The second waits at the row of the exercise: judged now, it would still see the scale the first has removed.
        locks.waitUntilWaiting(1);
        assertThat(second).isNotDone();
        locks.letTheFirstFinish();
        first.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        assertRefusedByTheRule(() -> second.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS));
        assertThat(statusOf(exercise)).isEqualTo("approved");
        assertThat(stored(exercise)).containsExactly("writing");
    }

    @Test
    void anApprovalAndTheRemovalOfTheOnlyScaleAtTheSameTimeDoNotBothSucceed() throws Exception {
        Exercise exercise = aDraft();
        exerciseScales.save(new ExerciseScale(exercise, grammar));
        Future<?> approval = locks.holdTheRowAfter(() -> change(APPROVED, exercise.getId()));

        Future<?> removal = locks.meanwhile(() ->
                oneTransaction.executeWithoutResult(status -> change(WITHOUT_THE_SCALE, exercise.getId(), grammar)));

        // The removal waits for the approval to end and is judged by what the approval has left.
        locks.waitUntilWaiting(1);
        assertThat(removal).isNotDone();
        locks.letTheFirstFinish();
        approval.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        assertRefusedByTheRule(() -> removal.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS));
        assertThat(statusOf(exercise)).isEqualTo("approved");
        assertThat(stored(exercise)).containsExactly("grammar");
    }

    // The kind of the exception depends on where the refusal passes through; the state the database gives does not.
    private static void assertRefusedByTheRule(ThrowingCallable work) {
        assertRefused(work, "23514", "An approved exercise must have a scale: exercise ");
    }

    private static void assertNotJudged(ThrowingCallable work) {
        assertRefused(
                work, "0A000", "The scales of an exercise are judged only in a READ COMMITTED transaction: exercise ");
    }

    private static void assertRefused(ThrowingCallable work, String state, String text) {
        assertThatThrownBy(work).rootCause().isInstanceOfSatisfying(SQLException.class, refusal -> {
            assertThat(refusal.getSQLState()).isEqualTo(state);
            assertThat(refusal.getMessage()).contains(text);
        });
    }

    private Exercise aDraft() {
        return aDraftOf(null);
    }

    private Exercise aDraftWithAType() {
        return aDraftOf(idOf("exercise_type", "code", "gap_bank"));
    }

    private Exercise aDraftOf(Long exerciseTypeId) {
        ExerciseHeading heading = new ExerciseHeading("1", null, "Complete the sentences.");
        return exercises.save(new Exercise(run, exerciseTypeId, heading, null, 3, codes.publicCode()));
    }

    private Exercise anApprovedOneWith(Long... scales) {
        Exercise exercise = aDraft();
        oneTransaction.executeWithoutResult(status -> {
            for (Long scale : scales) {
                exerciseScales.save(new ExerciseScale(exercise, scale));
            }
            change(APPROVED, exercise.getId());
        });
        return exercise;
    }

    // As the application: through its own connection and inside the transaction that is open.
    private void change(String statement, Object... values) {
        var query = entityManager.createNativeQuery(statement);
        for (int i = 0; i < values.length; i++) {
            query.setParameter(i + 1, values[i]);
        }
        query.executeUpdate();
    }

    private long queriesOf(Runnable reading) {
        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean before = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            reading.run();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(before);
        }
    }

    private static List<String> stored(Exercise exercise) {
        return asOwner()
                .queryForList(
                        "SELECT s.code FROM core.exercise_scale x JOIN core.scale s ON s.id = x.scale_id"
                                + " WHERE x.exercise_id = ? ORDER BY s.code",
                        String.class,
                        exercise.getId());
    }

    private static String statusOf(Exercise exercise) {
        return asOwner()
                .queryForObject("SELECT status FROM core.exercise WHERE id = ?", String.class, exercise.getId());
    }

    private static Long idOf(String table, String column, String value) {
        return asOwner()
                .queryForObject("SELECT id FROM core." + table + " WHERE " + column + " = ?", Long.class, value);
    }
}
