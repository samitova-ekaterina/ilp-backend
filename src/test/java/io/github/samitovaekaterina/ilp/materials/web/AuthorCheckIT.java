package io.github.samitovaekaterina.ilp.materials.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestLocks;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.materials.LibraryData;
import io.github.samitovaekaterina.ilp.materials.LibraryData.Details;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import io.github.samitovaekaterina.ilp.materials.service.AnswerCorrection;
import io.github.samitovaekaterina.ilp.materials.service.PartCorrection;
import io.github.samitovaekaterina.ilp.materials.service.WholeExercises;
import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.ObjectMapper;

/** What the author confirms and corrects in a parsed material, through the API and with the real database. */
@ExtendWith(OutputCaptureExtension.class)
class AuthorCheckIT extends IntegrationTestBase {

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    private static final String BANK = """
            {"bank": [{"id": "w1", "text": "boots"}, {"id": "w2", "text": "slippers"}, {"id": "w3", "text": "scarf"}]}
            """;

    private static final String TWO_GAPS = """
            {"parts": [{"id": "g1", "key": ["boots"], "position": 10, "isExample": false},
                       {"id": "g2", "key": ["slippers"], "position": 18, "isExample": false}]}
            """;

    private static final String NO_ANSWERS = """
            {"parts": [{"id": "g1", "key": [], "isExample": false}, {"id": "g2", "key": [], "isExample": false}]}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private MaterialRepository materials;

    @Autowired
    private WholeExercises exercises;

    @Autowired
    private AnswerCorrection correction;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    // The moments are written by this clock, and the clock of the database may go apart from it.
    @Autowired
    private Clock clock;

    private final LibraryData data = new LibraryData(asOwner());

    private TestUsers users;

    private TestLocks locks;

    private Cookie anna;

    private long material;

    private long run;

    private long firstExercise;

    private long exercise;

    @BeforeEach
    void prepareAParsedMaterialWithAnExercise() throws Exception {
        users = new TestUsers(mockMvc, "author-check.test");
        locks = new TestLocks(transactionManager);
        anna = users.learner("anna");
        material = data.material(users.idOf("anna"), "Unit 5", "B1", "parsed", UPLOADED);
        run = data.run(material, UPLOADED, "completed");
        firstExercise = data.typedExercise(run, "draft");
        exercise = firstExercise;
        data.share(exercise, BANK);
    }

    @AfterEach
    void removeTheUsersWithTheirMaterials() {
        locks.close();
        users.removeAll();
    }

    @Test
    void theLastConfirmedPlaceMakesTheExerciseReady() throws Exception {
        long flag = flagOn(data.task(exercise), "multiple_answers", "g1", null);
        expectNumbers(1, 0);

        Instant asked = clock.instant();
        confirm(flag).andExpect(status().isNoContent()).andExpect(content().string(""));

        assertThat(rowOf(flag)).containsEntry("status", "confirmed");
        assertThat(momentOf("SELECT closed_at FROM core.flag WHERE id = ?", flag))
                .isBetween(asked, clock.instant());
        expectNumbers(0, 1);
        Object closedAt = rowOf(flag).get("closed_at");
        confirm(flag)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("flag.closed"));
        assertThat(rowOf(flag)).containsEntry("closed_at", closedAt);
    }

    @Test
    void anExtraAnswerOfTheKeyIsConfirmedAndAnAnswerThatWasNotMatchedIsNot() throws Exception {
        long extra = data.flagOnExercise(exercise, Details.of("key_not_matched", "pending"));
        long missing = flagOn(data.task(exercise), "key_not_matched", "g1", null);

        confirm(extra).andExpect(status().isNoContent());
        confirm(missing)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("flag.not-confirmable"));
        assertThat(rowOf(missing)).containsEntry("status", "pending").containsEntry("closed_at", null);
    }

    // It does no harm: when the exercise is returned, its place stays checked.
    @Test
    void aPlaceOfAnExcludedExerciseIsConfirmed() throws Exception {
        long flag = flagOn(data.task(exercise), "multiple_answers", "g1", null);
        data.exclude(exercise);

        confirm(flag).andExpect(status().isNoContent());

        assertThat(rowOf(flag)).containsEntry("status", "confirmed");
    }

    // Two gaps without an answer: after the first one the exercise is not ready yet, and no data are wrong.
    @Test
    void theTwoMissingAnswersAreWrittenOneAfterTheOther() throws Exception {
        long task = data.task(exercise, "She wears ___ and ___.", NO_ANSWERS, 3, 1);
        long onTheWhole = flagOn(task, "key_not_matched", null, null);
        long onTheSecond = flagOn(task, "key_not_matched", "g2", "slipers");

        correct(1, key("g1", "Boots"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                                {"number": 1, "text": "She wears ___ and ___.", "page": 3, "body": {"parts": [
                                  {"id": "g1", "key": ["boots"], "isExample": false},
                                  {"id": "g2", "key": [], "isExample": false}]}}
                                """, JsonCompareMode.STRICT));
        assertThat(rowOf(onTheWhole)).containsEntry("status", "pending");
        expectNumbers(2, 0);

        correct(1, key("g2", "slippers")).andExpect(status().isOk());
        assertThat(rowOf(onTheWhole)).containsEntry("status", "corrected").containsEntry("original_value", null);
        assertThat(rowOf(onTheSecond)).containsEntry("status", "corrected").containsEntry("original_value", "slipers");
        expectNumbers(0, 1);
    }

    // The place keeps the answer of parsing, whatever number of times the author changes it.
    @Test
    void anApprovedExerciseIsCorrectedAndACorrectionWithoutAFlagIsNoPlace() throws Exception {
        long approved = data.typedExercise(run, "approved");
        data.share(approved, BANK);
        long task = data.task(approved, "She wears ___ and ___.", TWO_GAPS, 3, 1);
        String address = "/api/v1/exercises/" + data.codeOfExercise(approved) + "/tasks/1";

        send(patch(address), key("g1", "scarf")).andExpect(status().isOk());
        send(patch(address), key("g1", "scarf", "boots")).andExpect(status().isOk());

        List<Map<String, Object>> flags = asOwner()
                .queryForList(
                        "SELECT f.status, f.place_in_task, f.original_value, f.placed_by_user_id, r.code,"
                                + " f.placed_at = f.closed_at AS at_once FROM core.flag f"
                                + " JOIN core.flag_reason r ON r.id = f.flag_reason_id WHERE f.task_id = ?",
                        task);
        assertThat(flags)
                .containsExactly(Map.of(
                        "status", "corrected",
                        "place_in_task", "g1",
                        "original_value", "boots",
                        "placed_by_user_id", users.idOf("anna"),
                        "code", "enter_manually",
                        "at_once", true));
        assertThat(JsonPath.<List<String>>read(bodyOf(task), "$.parts[*].key[*]"))
                .containsExactly("scarf", "boots", "slippers");
        assertThat(JsonPath.<List<Integer>>read(bodyOf(task), "$.parts[*].position"))
                .containsExactly(10, 18);
        mockMvc.perform(get(addressOfTheMaterial("flagged-places")).cookie(anna))
                .andExpect(jsonPath("$.places").isEmpty());
    }

    // Both tasks have a part g1: only the one of the address is changed, with its own flag.
    @Test
    void theSecondTaskIsCorrectedAndTheFirstStaysAsItWas() throws Exception {
        long first = data.task(exercise, "one", TWO_GAPS, 3, 1);
        long second = data.task(exercise, "two", NO_ANSWERS, 3, 2);
        long onTheFirst = flagOn(first, "multiple_answers", "g1", null);
        long onTheSecond = flagOn(second, "key_not_matched", "g1", null);
        String before = bodyOf(first);

        correct(2, key("g1", "scarf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(2))
                .andExpect(jsonPath("$.body.parts[0].key").value("scarf"));

        assertThat(bodyOf(first)).isEqualTo(before);
        assertThat(rowOf(onTheFirst)).containsEntry("status", "pending");
        assertThat(JsonPath.<List<String>>read(bodyOf(second), "$.parts[*].key[*]"))
                .containsExactly("scarf");
        assertThat(rowOf(onTheSecond)).containsEntry("status", "corrected");
    }

    @Test
    void twoPartsAreCorrectedByOneRequestWithAllTheirPlaces() throws Exception {
        long task = data.task(exercise, "She wears ___ and ___.", TWO_GAPS, 3, 1);
        flagOn(task, "multiple_answers", "g1", null);
        flagOn(task, "text_in_image", null, null);
        expectNumbers(2, 0);

        correct(1, parts(part("g1", List.of("scarf")), part("g2", List.of("boots"))))
                .andExpect(status().isOk());

        assertThat(JsonPath.<List<String>>read(bodyOf(task), "$.parts[*].key[*]"))
                .containsExactly("scarf", "boots");
        assertThat(asOwner()
                        .queryForList(
                                "SELECT concat_ws(' ', place_in_task, status, original_value) FROM core.flag"
                                        + " WHERE task_id = ?",
                                String.class,
                                task))
                .containsExactlyInAnyOrder("g1 corrected boots", "corrected", "g2 corrected slippers");
        expectNumbers(0, 1);
    }

    // Jackson alone would read 2 as true and 1 as "1", and a wrong request would change the task.
    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"id\": \"g1\", \"isExample\": 2}",
                "{\"id\": \"g1\", \"isExample\": \"true\"}",
                "{\"id\": \"g1\", \"key\": [true]}",
                "{\"id\": \"g1\", \"key\": [2]}",
                "{\"id\": 1, \"key\": [\"scarf\"]}"
            })
    void aValueOfAnotherKindIsRefusedAndNothingIsChanged(String part) throws Exception {
        data.share(exercise, "{\"bank\": [{\"text\": \"true\"}, {\"text\": \"2\"}, {\"text\": \"scarf\"}]}");
        long task = data.task(exercise, "one", TWO_GAPS.replace("g2", "1"), 3, 1);
        long flag = flagOn(task, "multiple_answers", "g1", null);
        String before = bodyOf(task);

        correct(1, json("{\"parts\": [" + part + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("common.bad-request"));

        assertThat(bodyOf(task)).isEqualTo(before);
        assertThat(rowOf(flag)).containsEntry("status", "pending");
        // The same request with the right kinds is taken, so the kind alone was the fault.
        correct(1, json("{\"parts\": [{\"id\": \"1\", \"key\": [\"2\", \"true\"], \"isExample\": true}]}"))
                .andExpect(status().isOk());
    }

    private static Map<?, ?> json(String body) {
        return new ObjectMapper().readValue(body, Map.class);
    }

    @Test
    void theNumberOfReadsDoesNotGrowWithTheChangedParts() {
        long first = data.task(exercise, "one", gapsWithoutFlags(1), 3, 1);
        long second = data.task(exercise, "two", gapsWithoutFlags(20), 3, 2);

        long ofOne = readsOfACorrection(1, 1);
        long ofTwenty = readsOfACorrection(2, 20);

        assertThat(ofTwenty).isEqualTo(ofOne);
        assertThat(flagsOn(first)).isEqualTo(1);
        assertThat(flagsOn(second)).isEqualTo(20);
    }

    @Test
    void wrongInputIsNamedWithThePlaceOfItsPartAndNothingIsSaved() throws Exception {
        long task = data.task(exercise, "She wears ___ and ___.", TWO_GAPS, 3, 1);
        long flag = flagOn(task, "multiple_answers", "g1", null);
        String before = bodyOf(task);

        correct(1, parts(part("g1", List.of("scarf")), part("g2", List.of("hat")), part("g7", List.of("boots"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("common.bad-request"))
                .andExpect(jsonPath("$.errors[*].field").value(contains("parts[1].key", "parts[2].id")))
                .andExpect(jsonPath("$.errors[*].code").value(contains("not-in-bank", "unknown")));
        correct(1, Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("parts"))
                .andExpect(jsonPath("$.errors[0].code").value("missing"));
        mockMvc.perform(get("/api/v1/exercises/" + data.codeOfExercise(exercise))
                        .cookie(anna))
                .andExpect(status().isOk());
        users.send(patch("/api/v1/exercises/" + data.codeOfExercise(exercise) + "/tasks/one"), anna, key("g1", "scarf"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("type-mismatch"));

        assertThat(bodyOf(task)).isEqualTo(before);
        assertThat(rowOf(flag)).containsEntry("status", "pending");
    }

    @Test
    void neitherAnAnswerNorAWordOfTheBankNorAShortValueGetsIntoTheLog(CapturedOutput output) throws Exception {
        data.share(exercise, "{\"bank\": [{\"id\": \"w1\", \"text\": \"Quillfeather\"}]}");
        long task = data.task(exercise, "one", TWO_GAPS, 3, 1);
        long flag = flagOn(task, "multiple_answers", "g1", null);

        correct(1, key("g1", "Marrowdusk")).andExpect(status().isBadRequest());
        correct(1, key("g1", "Quillfeather")).andExpect(status().isOk());
        confirm(flag).andExpect(status().isConflict());
        whole().andExpect(status().isOk());

        assertThat(output)
                .doesNotContain("Marrowdusk")
                .doesNotContain("Quillfeather")
                .doesNotContain(data.codeOfExercise(exercise))
                .doesNotContain(data.codeOfFlag(flag));
    }

    @Test
    void anExerciseOfATypeWithoutARuleIsNotCorrected() throws Exception {
        data.task(exercise, "one", TWO_GAPS, 3, 1);
        data.giveType(exercise, "single_choice");

        correct(1, key("g1", "scarf"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("exercise.not-correctable"));
    }

    // An approved one goes through the trigger of its scales twice, as every change writes the whole row.
    @ParameterizedTest
    @ValueSource(strings = {"draft", "approved"})
    void anExerciseIsExcludedAndReturnedWithItsStatusAndItsPlaces(String status) throws Exception {
        exercise = data.typedExercise(run, status);
        data.exclude(firstExercise);
        long flag = flagOn(data.task(exercise), "multiple_answers", "g1", null);
        expectNumbers(1, 0);

        send(put(exclusion()), null)
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        Map<String, Object> excluded = rowOfTheExercise();
        assertThat(excluded).containsEntry("status", status);
        assertThat(excluded.get("excluded_at")).isNotNull();
        expectNumbers(0, 0);
        send(put(exclusion()), null).andExpect(status().isNoContent());
        assertThat(rowOfTheExercise()).isEqualTo(excluded);

        send(delete(exclusion()), null)
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        send(delete(exclusion()), null).andExpect(status().isNoContent());
        assertThat(rowOfTheExercise()).containsEntry("status", status).containsEntry("excluded_at", null);
        assertThat(rowOf(flag)).containsEntry("status", "pending");
        expectNumbers(1, 0);
        confirm(flag).andExpect(status().isNoContent());
        expectNumbers(0, "draft".equals(status) ? 1 : 0);
    }

    // The only thing its author can do with it.
    @Test
    void anExerciseWithoutATypeIsExcluded() throws Exception {
        exercise = data.exercise(run, "draft");

        send(put(exclusion()), null).andExpect(status().isNoContent());

        whole().andExpect(jsonPath("$.excluded").value(true));
    }

    @Test
    void anExerciseIsShownWholeWithItsBankAndAllItsTasks() throws Exception {
        data.head(exercise, 3, "2B", "Shoes", "Fill in the gaps.");
        long second = data.task(exercise, "one", TWO_GAPS, 3, 1);
        data.task(exercise, "two", NO_ANSWERS, 4, 1);
        flagOn(second, "multiple_answers", "g1", null);
        long another = data.typedExercise(run, "draft");
        data.task(another, "of another exercise", TWO_GAPS, 5, 1);

        whole().andExpect(content()
                .json(
                        """
                        {"id": "%s", "number": "2B", "title": "Shoes", "instruction": "Fill in the gaps.", "page": 3,
                         "status": "draft", "excluded": false, "type": "gap_bank", "pendingFlagCount": 1,
                         "sharedBody": %s, "tasks": [
                           {"number": 1, "text": "one", "page": 3, "body": %s},
                           {"number": 2, "text": "two", "page": 4, "body": %s}]}
                        """.formatted(data.codeOfExercise(exercise), BANK, TWO_GAPS, NO_ANSWERS),
                        JsonCompareMode.STRICT));

        data.exclude(exercise);
        whole().andExpect(jsonPath("$.excluded").value(true))
                .andExpect(jsonPath("$.pendingFlagCount").value(0))
                .andExpect(jsonPath("$.tasks.length()").value(2));
    }

    // The author looks at the exercise after the approval too, and while it is excluded.
    @Test
    void anApprovedExerciseIsShownWholeWhenItIsExcludedAndReturnedToo() throws Exception {
        exercise = data.typedExercise(run, "approved");
        data.share(exercise, BANK);
        data.task(exercise, "one", TWO_GAPS, 3, 1);
        data.task(exercise, "two", TWO_GAPS, 3, 2);
        correct(2, key("g2", "scarf")).andExpect(status().isOk());

        expectTheApprovedOne(false);
        send(put(exclusion()), null).andExpect(status().isNoContent());
        expectTheApprovedOne(true);
        send(delete(exclusion()), null).andExpect(status().isNoContent());
        expectTheApprovedOne(false);
    }

    private void expectTheApprovedOne(boolean excluded) throws Exception {
        whole().andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("approved"))
                .andExpect(jsonPath("$.excluded").value(excluded))
                .andExpect(jsonPath("$.sharedBody.bank[*].text").value(contains("boots", "slippers", "scarf")))
                .andExpect(jsonPath("$.tasks[*].number").value(contains(1, 2)))
                .andExpect(jsonPath("$.tasks[*].body.parts[*].key[*]")
                        .value(contains("boots", "slippers", "boots", "scarf")));
    }

    @Test
    void anExerciseWithoutATypeAndWithoutASharedPartIsShownToo() throws Exception {
        exercise = data.exercise(run, "draft");

        whole().andExpect(status().isOk())
                .andExpect(jsonPath("$.type").isEmpty())
                .andExpect(jsonPath("$.sharedBody").isEmpty())
                .andExpect(jsonPath("$.tasks").isEmpty());
    }

    // All reads touch the same tables, so no lock can stop the second one alone: the transaction itself is counted.
    @Test
    void allReadsOfAnExerciseShareOneTransaction() {
        data.task(exercise, "one", TWO_GAPS, 3, 1);
        Long owner = users.idOf("anna");
        String code = data.codeOfExercise(exercise);
        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean before = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            exercises.ownExercise(owner, code);

            assertThat(statistics.getSessionOpenCount()).isEqualTo(1);
            assertThat(statistics.getTransactionCount()).isEqualTo(1);
            assertThat(statistics.getPrepareStatementCount()).isEqualTo(3);
        } finally {
            statistics.setStatisticsEnabled(before);
        }
    }

    /** An action that changes a row of the material, as a request sends it. */
    enum Action {
        CONFIRMATION,
        CORRECTION,
        EXCLUSION
    }

    // The first request holds the row of the material; the second must wait for it and see what it has done.
    @ParameterizedTest
    @EnumSource
    void anActionWaitsForTheOneBeforeItAndReadsThePlaceAfterTheWait(Action action) throws Exception {
        long task = data.task(exercise, "one", TWO_GAPS, 3, 1);
        long flag = flagOn(task, "multiple_answers", "g1", null);
        Future<?> first = locks.holdTheRowAfter(() -> materials.lockById(material));

        Future<ResultActions> second = locks.meanwhile(() -> switch (action) {
            case CONFIRMATION -> confirm(flag);
            case CORRECTION -> correct(1, key("g1", "scarf"));
            case EXCLUSION -> send(put(exclusion()), null);
        });
        locks.waitUntilWaiting(1);
        // What the first request saves while the second waits: its own confirmation and another answer of the part.
        asOwner().update("UPDATE core.flag SET status = 'confirmed', closed_at = now() WHERE id = ?", flag);
        asOwner()
                .update(
                        "UPDATE core.task SET body = jsonb_set(body, '{parts,0,key}', '[\"slippers\"]') WHERE id = ?",
                        task);
        asOwner().update("UPDATE core.exercise SET status = 'approved' WHERE id = ?", exercise);
        Instant released = clock.instant();
        locks.letTheFirstFinish();
        first.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        ResultActions answer = second.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);

        switch (action) {
            case CONFIRMATION ->
                answer.andExpect(status().isConflict())
                        .andExpect(jsonPath("$.code").value("flag.closed"));
            case CORRECTION -> {
                answer.andExpect(status().isOk());
                assertThat(rowOf(flag))
                        .containsEntry("status", "corrected")
                        .containsEntry("original_value", "slippers");
                assertThat(momentOf("SELECT closed_at FROM core.flag WHERE id = ?", flag))
                        .isBetween(released, clock.instant());
            }
            case EXCLUSION -> {
                answer.andExpect(status().isNoContent());
                // The status that the first request has given is not written over by the one read before the wait.
                assertThat(rowOfTheExercise()).containsEntry("status", "approved");
                assertThat(momentOf("SELECT excluded_at FROM core.exercise WHERE id = ?", exercise))
                        .isBetween(released, clock.instant());
            }
        }
    }

    // The material is parsed anew during the wait, and the exercises of the earlier run are not shown any more.
    @Test
    void whatIsNotShownAfterTheWaitIsMissingAndStaysAsItWas() throws Exception {
        long task = data.task(exercise, "one", TWO_GAPS, 3, 1);
        long flag = flagOn(task, "multiple_answers", "g1", null);
        String before = bodyOf(task);
        Future<?> first = locks.holdTheRowAfter(() -> materials.lockById(material));
        Future<ResultActions> confirmation = locks.meanwhile(() -> confirm(flag));
        Future<ResultActions> correction = locks.meanwhile(() -> correct(1, key("g1", "scarf")));
        Future<ResultActions> exclusion = locks.meanwhile(() -> send(put(exclusion()), null));
        Future<ResultActions> itsReturn = locks.meanwhile(() -> send(delete(exclusion()), null));
        locks.waitUntilWaiting(4);
        data.run(material, UPLOADED.plusSeconds(60), "completed");
        locks.letTheFirstFinish();
        first.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);

        confirmation
                .get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("flag.not-found"));
        for (Future<ResultActions> answer : List.of(correction, exclusion, itsReturn)) {
            answer.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("exercise.not-found"));
        }
        assertThat(rowOf(flag)).containsEntry("status", "pending");
        assertThat(bodyOf(task)).isEqualTo(before);
        assertThat(rowOfTheExercise()).containsEntry("excluded_at", null);
    }

    // Both change one row of a task: without the common lock the later one would bring the earlier answer back.
    @Test
    void twoCorrectionsOfDifferentPartsAtOnceAreBothSaved() throws Exception {
        long task = data.task(exercise, "one", TWO_GAPS, 3, 1);
        Future<?> first = locks.holdTheRowAfter(() -> materials.lockById(material));
        Future<ResultActions> ofTheFirstGap = locks.meanwhile(() -> correct(1, key("g1", "scarf")));
        Future<ResultActions> ofTheSecondGap = locks.meanwhile(() -> correct(1, key("g2", "scarf")));
        locks.waitUntilWaiting(2);
        locks.letTheFirstFinish();
        first.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);

        for (Future<ResultActions> answer : List.of(ofTheFirstGap, ofTheSecondGap)) {
            answer.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS).andExpect(status().isOk());
        }

        assertThat(JsonPath.<List<String>>read(bodyOf(task), "$.parts[*].key[*]"))
                .containsExactly("scarf", "scarf");
    }

    private long flagOn(long task, String reason, String place, String originalValue) {
        return data.flagOnTask(task, new Details(reason, "pending", place, originalValue, null));
    }

    private ResultActions confirm(long flag) throws Exception {
        return send(post("/api/v1/flags/" + data.codeOfFlag(flag) + "/confirmation"), null);
    }

    private ResultActions correct(int number, Object body) throws Exception {
        return send(patch("/api/v1/exercises/" + data.codeOfExercise(exercise) + "/tasks/" + number), body);
    }

    private ResultActions whole() throws Exception {
        return mockMvc.perform(
                get("/api/v1/exercises/" + data.codeOfExercise(exercise)).cookie(anna));
    }

    private String exclusion() {
        return "/api/v1/exercises/" + data.codeOfExercise(exercise) + "/exclusion";
    }

    private Map<String, Object> rowOfTheExercise() {
        return asOwner().queryForMap("SELECT status, excluded_at FROM core.exercise WHERE id = ?", exercise);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, Object body) throws Exception {
        return users.send(request, anna, body);
    }

    private void expectNumbers(int pending, int ready) throws Exception {
        mockMvc.perform(get(addressOfTheMaterial("parsing-report")).cookie(anna))
                .andExpect(jsonPath("$.pendingFlagCount").value(pending))
                .andExpect(jsonPath("$.readyExerciseCount").value(ready));
    }

    private String addressOfTheMaterial(String part) {
        return "/api/v1/materials/" + data.codeOf(material) + "/" + part;
    }

    private static String gapsWithoutFlags(int count) {
        return IntStream.rangeClosed(1, count)
                .mapToObj("{\"id\": \"g%d\", \"key\": [\"boots\"], \"isExample\": false}"::formatted)
                .collect(Collectors.joining(", ", "{\"parts\": [", "]}"));
    }

    private static int flagsOn(long task) {
        return asOwner().queryForObject("SELECT count(*) FROM core.flag WHERE task_id = ?", Integer.class, task);
    }

    // The rows written are left out: each new flag is a row of its own.
    private long readsOfACorrection(int number, int parts) {
        List<PartCorrection> corrections = IntStream.rangeClosed(1, parts)
                .mapToObj(i -> new PartCorrection("g" + i, List.of("scarf"), null))
                .toList();
        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean before = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            correction.correct(users.idOf("anna"), data.codeOfExercise(exercise), number, corrections);
            return statistics.getPrepareStatementCount()
                    - statistics.getEntityInsertCount()
                    - statistics.getEntityUpdateCount();
        } finally {
            statistics.setStatisticsEnabled(before);
        }
    }

    private static Map<String, Object> key(String id, String... answers) {
        return parts(part(id, List.of(answers)));
    }

    @SafeVarargs
    private static Map<String, Object> parts(Map<String, Object>... parts) {
        return Map.of("parts", List.of(parts));
    }

    private static Map<String, Object> part(String id, List<String> key) {
        return Map.of("id", id, "key", key);
    }

    private static Map<String, Object> rowOf(long flag) {
        return asOwner().queryForMap("SELECT * FROM core.flag WHERE id = ?", flag);
    }

    private static Instant momentOf(String question, long id) {
        return asOwner().queryForObject(question, Instant.class, id);
    }

    private static String bodyOf(long task) {
        return asOwner().queryForObject("SELECT body::text FROM core.task WHERE id = ?", String.class, task);
    }
}
