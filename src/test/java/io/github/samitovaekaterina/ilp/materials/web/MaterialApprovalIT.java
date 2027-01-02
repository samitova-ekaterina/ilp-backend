package io.github.samitovaekaterina.ilp.materials.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestLocks;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.materials.LibraryData;
import io.github.samitovaekaterina.ilp.materials.LibraryData.Details;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import io.github.samitovaekaterina.ilp.materials.service.MaterialApproval;
import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;

/** The approval of a checked material, through the API and with the real database, its triggers and its catalogue. */
class MaterialApprovalIT extends IntegrationTestBase {

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    private static final String BANK = "{\"bank\": [{\"id\": \"w1\", \"text\": \"boots\"}]}";

    private static final String ANSWERED =
            "{\"parts\": [{\"id\": \"g1\", \"key\": [\"boots\"], \"isExample\": false}]}";

    private static final String NOT_ANSWERED = "{\"parts\": [{\"id\": \"g1\", \"key\": [], \"isExample\": false}]}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private MaterialRepository materials;

    @Autowired
    private MaterialApproval approval;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private final LibraryData data = new LibraryData(asOwner());

    private TestUsers users;

    private TestLocks locks;

    private Cookie anna;

    private long material;

    private long run;

    @BeforeEach
    void prepareAParsedMaterial() throws Exception {
        users = new TestUsers(mockMvc, "material-approval.test");
        locks = new TestLocks(transactionManager);
        anna = users.learner("anna");
        material = data.material(users.idOf("anna"), "Unit 5", "B1", "parsed", UPLOADED);
        run = data.run(material, UPLOADED, "completed");
    }

    @AfterEach
    void removeTheUsersWithTheirMaterials() {
        locks.close();
        users.removeAll();
    }

    // The excluded one and the one without a type neither are approved nor stand in the way.
    @Test
    void everyReadyExerciseIsApprovedWithItsScales() throws Exception {
        long first = gaps(ANSWERED);
        long second = gaps(ANSWERED);
        data.head(second, 2, null, null, "Practise your grammar.");
        long excluded = gaps(ANSWERED);
        data.exclude(excluded);
        long withoutAType = data.exercise(run, "draft");
        data.flagOnExercise(withoutAType, Details.of("type_not_recognized", "pending"));

        approve(Map.of()).andExpect(status().isOk()).andExpect(content().json("""
                                {"approvedExerciseCount": 2, "pendingFlagCount": 0, "readyExerciseCount": 0}
                                """, JsonCompareMode.STRICT));

        assertThat(statusesOf(first, second, excluded, withoutAType))
                .containsExactly("approved", "approved", "draft", "draft");
        assertThat(scalesOf(first)).containsExactly("vocabulary");
        assertThat(scalesOf(second)).containsExactly("grammar");
        assertThat(scalesOf(excluded)).isEmpty();
        report().andExpect(jsonPath("$.approvedExerciseCount").value(2))
                .andExpect(jsonPath("$.readyExerciseCount").value(0))
                .andExpect(jsonPath("$.canDelete").value(false));
        approve(Map.of("mode", "all"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("material.nothing-to-approve"));
    }

    @Test
    void theReadyOnesAreApprovedFirstAndTheRestAfterTheirPlacesAreChecked() throws Exception {
        long ready = gaps(ANSWERED);
        long waiting = gaps(NOT_ANSWERED);
        long flag = data.flagOnTask(taskOf(waiting), new Details("key_not_matched", "pending", "g1", null, null));

        approve(Map.of())
                .andExpect(status().isConflict())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.code").value("material.places-not-checked"))
                .andExpect(jsonPath("$.pendingFlagCount").value(1))
                .andExpect(jsonPath("$.readyExerciseCount").value(1))
                .andExpect(jsonPath("$.exercises").doesNotExist());
        assertThat(statusesOf(ready, waiting)).containsExactly("draft", "draft");

        approve(Map.of("mode", "ready"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvedExerciseCount").value(1))
                .andExpect(jsonPath("$.pendingFlagCount").value(1));
        assertThat(statusesOf(ready, waiting)).containsExactly("approved", "draft");

        String address = "/api/v1/exercises/" + data.codeOfExercise(waiting) + "/tasks/1";
        users.send(patch(address), anna, Map.of("parts", List.of(Map.of("id", "g1", "key", List.of("boots")))))
                .andExpect(status().isOk());
        approve(Map.of("mode", "all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvedExerciseCount").value(2));
        assertThat(data.codeOfFlag(flag)).isNotNull();
        assertThat(statusesOf(ready, waiting)).containsExactly("approved", "approved");
    }

    // A returned draft is approved by the next approval; a returned exercise that was approved stays approved.
    @Test
    void anExcludedDraftIsApprovedAfterItsReturn() throws Exception {
        long exercise = gaps(ANSWERED);
        String exclusion = "/api/v1/exercises/" + data.codeOfExercise(exercise) + "/exclusion";
        users.send(put(exclusion), anna, null).andExpect(status().isNoContent());
        approve(Map.of()).andExpect(jsonPath("$.code").value("material.nothing-to-approve"));

        users.send(delete(exclusion), anna, null).andExpect(status().isNoContent());
        approve(Map.of()).andExpect(jsonPath("$.approvedExerciseCount").value(1));
        users.send(put(exclusion), anna, null).andExpect(status().isNoContent());
        users.send(delete(exclusion), anna, null).andExpect(status().isNoContent());

        assertThat(statusesOf(exercise)).containsExactly("approved");
        report().andExpect(jsonPath("$.approvedExerciseCount").value(1));
    }

    @Test
    void damagedExercisesAreNamedAndNothingIsApproved() throws Exception {
        long whole = gaps(ANSWERED);
        long withoutAnAnswer = gaps(NOT_ANSWERED);
        long withoutABank = gaps(ANSWERED);
        data.share(withoutABank, null);
        long withoutTasks = gaps(ANSWERED);
        asOwner().update("DELETE FROM core.task WHERE exercise_id = ?", withoutTasks);

        approve(Map.of())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("exercise.body-invalid"))
                .andExpect(jsonPath("$.exercises")
                        .value(containsInAnyOrder(
                                data.codeOfExercise(withoutAnAnswer),
                                data.codeOfExercise(withoutABank),
                                data.codeOfExercise(withoutTasks))))
                .andExpect(jsonPath("$.pendingFlagCount").doesNotExist());

        assertThat(statusesOf(whole, withoutAnAnswer, withoutABank, withoutTasks))
                .containsOnly("draft");
        assertThat(scalesOf(whole)).isEmpty();
    }

    @Test
    void onlyTheShownRunOfThisMaterialIsApproved() throws Exception {
        long shown = run;
        users.learner("boris");
        run = data.run(data.material(users.idOf("boris"), "Unit 1", "B1", "parsed", UPLOADED), UPLOADED, "completed");
        long ofBoris = gaps(ANSWERED);
        run = data.run(data.material(users.idOf("anna"), "Unit 2", "B1", "parsed", UPLOADED), UPLOADED, "completed");
        long ofAnotherMaterial = gaps(ANSWERED);
        run = data.run(material, UPLOADED.minusSeconds(60), "completed");
        long ofAnEarlierRun = gaps(ANSWERED);
        run = shown;
        long own = gaps(ANSWERED);

        approve(Map.of())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvedExerciseCount").value(1));

        assertThat(statusesOf(own, ofBoris, ofAnotherMaterial, ofAnEarlierRun))
                .containsExactly("approved", "draft", "draft", "draft");
    }

    // The second of two has the row of its scale already, so the database refuses it in the middle of the operation.
    @Test
    void aFailureInTheMiddleLeavesNothingApproved() throws Exception {
        long first = gaps(ANSWERED);
        long second = gaps(ANSWERED);
        asOwner()
                .update(
                        "INSERT INTO core.exercise_scale (exercise_id, scale_id)"
                                + " SELECT ?, id FROM core.scale WHERE code = 'vocabulary'",
                        second);

        approve(Map.of()).andExpect(status().isInternalServerError());

        assertThat(statusesOf(first, second)).containsExactly("draft", "draft");
        assertThat(scalesOf(first)).isEmpty();
    }

    @Test
    void anUnknownModeIsAFaultOfItsField() throws Exception {
        approve(Map.of("mode", "everything"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field").value(contains("mode")))
                .andExpect(jsonPath("$.errors[*].code").value(contains("unknown")));
    }

    // Only one of the two writes the scales: the second would fail on their key.
    @Test
    void ofTwoApprovalsAtOnceTheSecondFindsNothingToApprove() throws Exception {
        long exercise = gaps(ANSWERED);
        Long owner = users.idOf("anna");
        String code = data.codeOf(material);
        Future<?> first = locks.holdTheRowAfter(() -> approval.approve(owner, code, null));
        Future<ResultActions> second = locks.meanwhile(() -> approve(Map.of()));
        locks.waitUntilWaiting(1);
        locks.letTheFirstFinish();
        first.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);

        second.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("material.nothing-to-approve"));
        assertThat(statusesOf(exercise)).containsExactly("approved");
        assertThat(scalesOf(exercise)).containsExactly("vocabulary");
    }

    // A correction saved during the wait is checked and read: with the old answer the exercise would be damaged.
    @Test
    void anApprovalWaitsForACorrectionAndReadsItsAnswer() throws Exception {
        long exercise = gaps(NOT_ANSWERED);
        Future<?> first = locks.holdTheRowAfter(() -> materials.lockById(material));
        Future<ResultActions> second = locks.meanwhile(() -> approve(Map.of()));
        locks.waitUntilWaiting(1);
        asOwner().update("UPDATE core.task SET body = ?::jsonb WHERE exercise_id = ?", ANSWERED, exercise);
        locks.letTheFirstFinish();
        first.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);

        second.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS).andExpect(status().isOk());
        assertThat(statusesOf(exercise)).containsExactly("approved");
    }

    @Test
    void theNumberOfReadsDoesNotGrowWithTheExercises() {
        gaps(ANSWERED);
        long forOne = readsOfAnApproval();
        for (int i = 0; i < 20; i++) {
            gaps(ANSWERED);
        }

        assertThat(readsOfAnApproval()).isEqualTo(forOne);
    }

    @ParameterizedTest
    @ValueSource(strings = {"learner", "teacher"})
    void aLearnerAndATeacherEachApproveTheirOwn(String role) throws Exception {
        Cookie vera = "teacher".equals(role) ? users.onlyTeacher("vera") : users.learner("vera");
        long own = data.material(users.idOf("vera"), "Unit 1", "B1", "parsed", UPLOADED);
        run = data.run(own, UPLOADED, "completed");
        gaps(ANSWERED);

        users.send(post(addressOf(own)), vera, Map.of()).andExpect(status().isOk());
    }

    @Test
    void whoIsNotTheOwnerApprovesNothing() throws Exception {
        long exercise = gaps(ANSWERED);
        Cookie boris = users.learner("boris");

        users.send(post(addressOf(material)), null, Map.of()).andExpect(status().isUnauthorized());
        users.send(post(addressOf(material)), boris, Map.of())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("material.not-found"));
        asOwner().update("UPDATE core.material SET processing_status = 'processing' WHERE id = ?", material);
        approve(Map.of())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("material.not-parsed"));
        data.archive(material);
        approve(Map.of()).andExpect(status().isNotFound());

        assertThat(statusesOf(exercise)).containsExactly("draft");
    }

    // Writes one statement for each exercise and each scale, so only the queries are counted.
    private long readsOfAnApproval() {
        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean before = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            approval.approve(users.idOf("anna"), data.codeOf(material), "all");
            return statistics.getPrepareStatementCount()
                    - statistics.getEntityInsertCount()
                    - statistics.getEntityUpdateCount();
        } finally {
            statistics.setStatisticsEnabled(before);
        }
    }

    // No place waits, so nothing but the body of the second task tells that its answer is missing.
    @Test
    void theSecondTaskIsCheckedAndGivesItsScaleAsTheFirstOneDoes() throws Exception {
        long exercise = gaps(ANSWERED);
        long second = data.task(exercise, "He ___ (like) it.", NOT_ANSWERED, 1, 2);
        data.share(
                exercise, "{\"bank\": [{\"id\": \"w1\", \"text\": \"boots\"}, {\"id\": \"w2\", \"text\": \"likes\"}]}");

        approve(Map.of())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.exercises").value(data.codeOfExercise(exercise)));
        assertThat(statusesOf(exercise)).containsExactly("draft");
        assertThat(scalesOf(exercise)).isEmpty();

        asOwner()
                .update(
                        "UPDATE core.task SET body = ?::jsonb WHERE id = ?",
                        ANSWERED.replace("boots", "likes"),
                        second);
        approve(Map.of()).andExpect(status().isOk());

        assertThat(scalesOf(exercise)).containsExactly("grammar", "vocabulary");
    }

    // The words of such gaps are typed: a bank may stand beside them, and the catalogue does not demand one.
    @Test
    void anExerciseWithoutABankThatItsTypeDoesNotDemandIsApproved() throws Exception {
        long exercise = gaps(ANSWERED);
        data.giveType(exercise, "gap_no_bank");
        asOwner().update("UPDATE core.exercise SET shared_body = NULL WHERE id = ?", exercise);

        approve(Map.of()).andExpect(status().isOk());

        assertThat(statusesOf(exercise)).containsExactly("approved");
    }

    private long gaps(String body) {
        long exercise = data.typedExercise(run, "draft");
        data.withoutScales(exercise);
        data.share(exercise, BANK);
        data.task(exercise, "She wears ___.", body, 1, 1);
        return exercise;
    }

    private static long taskOf(long exercise) {
        return asOwner().queryForObject("SELECT id FROM core.task WHERE exercise_id = ?", Long.class, exercise);
    }

    private ResultActions approve(Map<String, Object> body) throws Exception {
        return users.send(post(addressOf(material)), anna, body);
    }

    private String addressOf(long ofMaterial) {
        return "/api/v1/materials/" + data.codeOf(ofMaterial) + "/approval";
    }

    private ResultActions report() throws Exception {
        return mockMvc.perform(get("/api/v1/materials/" + data.codeOf(material) + "/parsing-report")
                .cookie(anna));
    }

    private static List<String> statusesOf(long... exercises) {
        Map<Long, String> found = new HashMap<>();
        asOwner().query("SELECT id, status FROM core.exercise", row -> {
            found.put(row.getLong(1), row.getString(2));
        });
        return Arrays.stream(exercises).mapToObj(found::get).toList();
    }

    private static List<String> scalesOf(long exercise) {
        return asOwner()
                .queryForList(
                        "SELECT s.code FROM core.exercise_scale l JOIN core.scale s ON s.id = l.scale_id"
                                + " WHERE l.exercise_id = ? ORDER BY s.code",
                        String.class,
                        exercise);
    }
}
