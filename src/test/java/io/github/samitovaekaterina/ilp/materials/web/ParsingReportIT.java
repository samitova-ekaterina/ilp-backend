package io.github.samitovaekaterina.ilp.materials.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestLocks;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.materials.LibraryData;
import io.github.samitovaekaterina.ilp.materials.LibraryData.Details;
import io.github.samitovaekaterina.ilp.materials.service.ParsingReports;
import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;

class ParsingReportIT extends IntegrationTestBase {

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private ParsingReports reports;

    private final LibraryData data = new LibraryData(asOwner());

    private TestUsers users;

    private TestLocks locks;

    private Cookie anna;

    @BeforeEach
    void prepareTheOwner() throws Exception {
        users = new TestUsers(mockMvc, "parsing-report.test");
        locks = new TestLocks(transactionManager);
        anna = users.learner("anna");
    }

    @AfterEach
    void removeTheUsersWithTheirMaterials() {
        locks.close();
        users.removeAll();
    }

    // Counted by hand: 2 + 3 + 2 + 1 tasks with a type and 2 without; excluded exercises and the earlier run are out.
    @Test
    void theNumbersAreThoseOfTheShownRunWithoutExcludedExercises() throws Exception {
        long material = material("parsed");
        long run = data.run(material, UPLOADED.plusSeconds(200), "completed");
        long earlier = data.run(material, UPLOADED.plusSeconds(100), "completed");
        data.pagesWithoutText(run, 4, 9);
        data.pagesWithoutText(earlier, 1);
        long onATask = data.typedExercise(run, "draft");
        long twice = data.task(onATask);
        data.flagOnTask(twice, pending("key_not_matched"));
        data.flagOnTask(twice, pending("multiple_answers"));
        data.task(onATask);
        long onTheExercise = data.typedExercise(run, "draft");
        data.flagOnExercise(onTheExercise, pending("text_in_image"));
        data.flagOnTask(data.task(onTheExercise), pending("multiple_answers"));
        data.task(onTheExercise);
        data.task(onTheExercise);
        long approved = data.typedExercise(run, "approved");
        data.flagOnTask(data.task(approved), Details.of("multiple_answers", "confirmed"));
        data.task(approved);
        data.flagOnTask(data.task(data.typedExercise(run, "draft")), Details.of("key_not_matched", "corrected"));
        long withoutAType = data.exercise(run, "draft");
        data.flagOnExercise(withoutAType, pending("type_not_recognized"));
        data.task(withoutAType);
        data.task(withoutAType);
        data.flagOnExercise(data.typedExercise(run, "draft"), pending("depends_on_previous"));
        long excluded = data.typedExercise(run, "draft");
        data.flagOnExercise(excluded, pending("example_instead_of_answer"));
        data.flagOnTask(data.task(excluded), pending("multiple_answers"));
        data.exclude(excluded);
        long excludedWithoutAType = data.exercise(run, "draft");
        data.task(excludedWithoutAType);
        data.exclude(excludedWithoutAType);
        long excludedAfterApproval = data.typedExercise(run, "approved");
        data.task(excludedAfterApproval);
        data.exclude(excludedAfterApproval);
        long old = data.typedExercise(earlier, "draft");
        data.flagOnTask(data.task(old), pending("multiple_answers"));

        report(material)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                                {"id": "%s", "name": "Unit 5",
                                 "tasks": {"total": 10, "recognized": 4, "flagged": 4, "notParsed": 2},
                                 "reasons": [{"reason": "multiple_answers", "pendingFlagCount": 2},
                                             {"reason": "text_in_image", "pendingFlagCount": 1},
                                             {"reason": "depends_on_previous", "pendingFlagCount": 1},
                                             {"reason": "key_not_matched", "pendingFlagCount": 1}],
                                 "pagesWithoutText": [4, 9], "pendingFlagCount": 5, "readyExerciseCount": 1,
                                 "exerciseCount": 9, "approvedExerciseCount": 1, "canDelete": false}
                                """.formatted(data.codeOf(material)), JsonCompareMode.STRICT));
        mockMvc.perform(get("/api/v1/materials").cookie(anna))
                .andExpect(jsonPath("$.content[0].pendingFlagCount").value(5));
    }

    // An answer the key has too many and an answer it lacks are one reason in the database and two in the report.
    @Test
    void anExtraAnswerOfTheKeyHasARowOfItsOwnRightAfterTheAnswersThatWereNotMatched() throws Exception {
        long material = material("parsed");
        long run = data.run(material, UPLOADED, "completed");
        long first = data.typedExercise(run, "draft");
        data.flagOnExercise(first, pending("key_not_matched"));
        data.flagOnExercise(data.typedExercise(run, "draft"), pending("key_not_matched"));
        data.flagOnTask(data.task(first), pending("key_not_matched"));
        data.flagOnExercise(first, pending("multiple_answers"));
        data.flagOnTask(data.task(first), pending("multiple_answers"));
        data.flagOnTask(data.task(first), pending("bank_word_repeated"));

        report(material)
                .andExpect(jsonPath("$.pendingFlagCount").value(6))
                .andExpect(content().json("""
                                {"reasons": [{"reason": "multiple_answers", "pendingFlagCount": 2},
                                             {"reason": "key_not_matched", "pendingFlagCount": 1},
                                             {"reason": "key_answer_extra", "pendingFlagCount": 2},
                                             {"reason": "bank_word_repeated", "pendingFlagCount": 1}]}
                                """));
        assertThat(JsonPath.<List<String>>read(body(report(material)), "$.reasons[*].reason"))
                .containsExactly("multiple_answers", "key_not_matched", "key_answer_extra", "bank_word_repeated");
    }

    @Test
    void aParsedMaterialWithoutExercisesHasZeros() throws Exception {
        long material = material("parsed");
        data.run(material, UPLOADED, "completed");

        report(material)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                                {"id": "%s", "name": "Unit 5",
                                 "tasks": {"total": 0, "recognized": 0, "flagged": 0, "notParsed": 0},
                                 "reasons": [], "pagesWithoutText": [], "pendingFlagCount": 0, "readyExerciseCount": 0,
                                 "exerciseCount": 0, "approvedExerciseCount": 0, "canDelete": true}
                                """.formatted(data.codeOf(material)), JsonCompareMode.STRICT));
    }

    // Two are ready: one without flags and one whose flags are closed. Each of the others lacks one condition.
    @Test
    void anExerciseIsReadyWhenItIsADraftWithATypeNotExcludedAndHasNoPlaceToCheck() throws Exception {
        long material = material("parsed");
        long run = data.run(material, UPLOADED, "completed");
        data.typedExercise(run, "draft");
        long checked = data.typedExercise(run, "draft");
        data.flagOnExercise(checked, Details.of("text_in_image", "confirmed"));
        data.flagOnTask(data.task(checked), Details.of("multiple_answers", "corrected"));
        data.typedExercise(run, "approved");
        data.exercise(run, "draft");
        data.exclude(data.typedExercise(run, "draft"));
        data.flagOnExercise(data.typedExercise(run, "draft"), pending("text_in_image"));
        data.flagOnTask(data.task(data.typedExercise(run, "draft")), pending("multiple_answers"));

        report(material).andExpect(jsonPath("$.readyExerciseCount").value(2));
    }

    // The first run was slow: it began earlier and ended later than the one whose exercises are shown.
    @Test
    void theShownRunIsTheOneBegunLastEvenWhenAnEarlierOneEndedAfterIt() throws Exception {
        long material = material("parsed");
        data.pagesWithoutText(data.run(material, UPLOADED.plusSeconds(100), "completed"), 5);
        long slow = data.run(material, UPLOADED, "completed");
        data.pagesWithoutText(slow, 1);
        data.endRun(slow, UPLOADED.plusSeconds(900));

        report(material).andExpect(jsonPath("$.pagesWithoutText").value(contains(5)));
    }

    @Test
    void anApprovedExerciseThatWasExcludedStillForbidsTheDeletion() throws Exception {
        long material = material("parsed");
        data.exclude(data.typedExercise(data.run(material, UPLOADED, "completed"), "approved"));

        report(material)
                .andExpect(jsonPath("$.approvedExerciseCount").value(0))
                .andExpect(jsonPath("$.canDelete").value(false));
    }

    // Two flags on one task are two places and one flagged task.
    @Test
    void theLibraryTheReportThePlacesAndTheExercisesGiveOneNumberOfPlaces() throws Exception {
        long material = material("parsed");
        long exercise = data.typedExercise(data.run(material, UPLOADED, "completed"), "draft");
        data.flagOnExercise(
                data.typedExercise(data.run(material, UPLOADED.minusSeconds(9), "completed"), "draft"), "pending");
        long task = data.task(exercise);
        data.flagOnTask(task, pending("multiple_answers"));
        data.flagOnTask(task, pending("key_not_matched"));
        long third = data.flagOnTask(task, pending("bank_word_repeated"));
        data.task(exercise);

        everyAnswerCounts(material, 3);

        asOwner().update("UPDATE core.flag SET status = 'confirmed' WHERE id = ?", third);
        everyAnswerCounts(material, 2);
    }

    private void everyAnswerCounts(long material, int places) throws Exception {
        String address = "/api/v1/materials/" + data.codeOf(material);
        report(material)
                .andExpect(jsonPath("$.pendingFlagCount").value(places))
                .andExpect(jsonPath("$.tasks.flagged").value(1));
        mockMvc.perform(get("/api/v1/materials").cookie(anna))
                .andExpect(jsonPath("$.content[0].pendingFlagCount").value(places));
        mockMvc.perform(get(address + "/flagged-places").cookie(anna))
                .andExpect(jsonPath("$.pendingFlagCount").value(places))
                .andExpect(jsonPath("$.places[?(@.checked == false)]").value(hasSize(places)));
        mockMvc.perform(get(address + "/exercises").cookie(anna))
                .andExpect(jsonPath("$[0].pendingFlagCount").value(places));
    }

    // Without this number the screen would show nothing left to do, and the exercise would never reach a learner.
    @Test
    void aDraftReturnedAfterTheOthersWereApprovedIsSeenAsReady() throws Exception {
        long material = material("parsed");
        long run = data.run(material, UPLOADED, "completed");
        data.typedExercise(run, "approved");
        data.typedExercise(run, "draft");

        report(material)
                .andExpect(jsonPath("$.pendingFlagCount").value(0))
                .andExpect(jsonPath("$.approvedExerciseCount").value(1))
                .andExpect(jsonPath("$.readyExerciseCount").value(1));
    }

    // No flag of parsing says so, but the sum of the reasons must stay the number of places.
    @Test
    void aFlagThatAUserPlacedIsCountedWithItsReason() throws Exception {
        long material = material("parsed");
        long exercise = data.typedExercise(data.run(material, UPLOADED, "completed"), "approved");
        data.flagOnExercise(exercise, new Details("reported_as_wrong", "pending", null, null, users.idOf("anna")));

        report(material)
                .andExpect(jsonPath("$.pendingFlagCount").value(1))
                .andExpect(jsonPath("$.reasons[*].reason").value(contains("reported_as_wrong")));
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "none",
            value = {
                "processing, none",
                "processing, completed",
                "not_parsed, completed",
                "not_parsed, failed",
                "text_not_extracted, text_not_extracted",
                "parsed, none",
                "parsed, timed_out"
            })
    void aMaterialThatIsNotParsedOrHasNoCompletedRunHasNoReport(String processing, String outcome) throws Exception {
        long material = material(processing);
        data.run(material, UPLOADED, outcome);

        report(material)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("material.not-parsed"));
    }

    @Test
    void theReportIsReadFromOneSnapshotWhenAPlaceIsConfirmedBetweenItsReads() throws Exception {
        long material = material("parsed");
        long run = data.run(material, UPLOADED, "completed");
        long flag = data.flagOnTask(data.task(data.typedExercise(run, "draft")), pending("multiple_answers"));
        String before = body(report(material).andExpect(status().isOk()));

        String during;
        // The owner locks the reasons: the report has read the row of the material and stops at its breakdown.
        try (Connection connection = asOwner().getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            JdbcTemplate owning = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            owning.execute("LOCK TABLE core.flag_reason IN ACCESS EXCLUSIVE MODE");
            Future<ResultActions> answer = locks.meanwhile(() -> report(material));
            locks.waitUntilWaiting(1);
            owning.update("UPDATE core.flag SET status = 'confirmed' WHERE id = ?", flag);
            connection.commit();
            during = body(
                    answer.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS).andExpect(status().isOk()));
        }

        assertThat(during).isEqualTo(before);
        report(material)
                .andExpect(jsonPath("$.pendingFlagCount").value(0))
                .andExpect(jsonPath("$.readyExerciseCount").value(1));
    }

    // A read in a transaction of its own would see another moment than the rest of the report.
    @Test
    void allReadsOfTheReportShareOneTransaction() {
        long material = material("parsed");
        data.run(material, UPLOADED, "completed");
        Long owner = users.idOf("anna");
        String code = data.codeOf(material);
        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean before = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            reports.ownReport(owner, code);

            // A read outside every transaction opens a session of its own too.
            assertThat(statistics.getSessionOpenCount()).isEqualTo(1);
            assertThat(statistics.getTransactionCount()).isEqualTo(1);
        } finally {
            statistics.setStatisticsEnabled(before);
        }
    }

    private long material(String processing) {
        return data.material(users.idOf("anna"), "Unit 5", "B1", processing, UPLOADED);
    }

    private static Details pending(String reason) {
        return Details.of(reason, "pending");
    }

    private ResultActions report(long material) throws Exception {
        return mockMvc.perform(get("/api/v1/materials/" + data.codeOf(material) + "/parsing-report")
                .cookie(anna));
    }

    private static String body(ResultActions answer) throws Exception {
        return answer.andReturn().getResponse().getContentAsString();
    }
}
