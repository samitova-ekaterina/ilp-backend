package io.github.samitovaekaterina.ilp.materials.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestLocks;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.materials.LibraryData;
import io.github.samitovaekaterina.ilp.materials.LibraryData.Details;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.time.Instant;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;

class FlaggedPlacesIT extends IntegrationTestBase {

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    private static final String TWO_GAPS = """
            {"parts": [{"id": "g2", "key": ["boots"], "isExample": false},
                       {"id": "g10", "key": [], "isExample": false}]}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final LibraryData data = new LibraryData(asOwner());

    private TestUsers users;

    private TestLocks locks;

    private Cookie anna;

    private long material;

    private long run;

    @BeforeEach
    void prepareAParsedMaterial() throws Exception {
        users = new TestUsers(mockMvc, "flagged-places.test");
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

    // The rows are written from the end of the document to its beginning, so no order of the rows gives this answer.
    @Test
    void thePlacesComeInTheOrderOfTheDocument() throws Exception {
        long onTheLastPage = data.typedExercise(run, "draft");
        data.head(onTheLastPage, 7, null, null, "Read.");
        String last = flagOnExercise(onTheLastPage, "text_in_image");
        long withoutTasks = data.typedExercise(run, "draft");
        data.head(withoutTasks, 3, null, null, "Draw.");
        String ofNoTasks = flagOnExercise(withoutTasks, "text_in_image");
        // Its heading is the last thing on page 3, and its tasks begin at the top of page 4.
        long acrossPages = data.typedExercise(run, "draft");
        data.head(acrossPages, 3, null, null, "Match.");
        String onTheNextPage = flagOnTask(data.task(acrossPages, "a", "{}", 4, 1), "multiple_answers", null);
        long low = data.typedExercise(run, "draft");
        data.head(low, 3, null, null, "Choose.");
        String below = flagOnTask(data.task(low, "b", "{}", 3, 12), "multiple_answers", null);
        long high = data.typedExercise(run, "draft");
        data.head(high, 3, null, null, "Fill in.");
        long first = data.task(high, "c", TWO_GAPS, 3, 2);
        long second = data.task(high, "d", TWO_GAPS, 3, 3);
        String ofTheSecond = flagOnTask(second, "multiple_answers", "g2");
        String nowhere = flagOnTask(first, "bank_word_repeated", null);
        String inAnUnknownPart = flagOnTask(first, "multiple_answers", "g99");
        String inTheTenthGap = flagOnTask(first, "multiple_answers", "g10");
        String inTheSecondGap = flagOnTask(first, "multiple_answers", "g2");
        String onAllOfIt = flagOnExercise(high, "depends_on_previous");

        places().andExpect(status().isOk())
                .andExpect(jsonPath("$.places[*].id")
                        .value(contains(
                                onAllOfIt,
                                inTheSecondGap,
                                inTheTenthGap,
                                nowhere,
                                inAnUnknownPart,
                                ofTheSecond,
                                below,
                                onTheNextPage,
                                ofNoTasks,
                                last)));
    }

    @Test
    void aPlaceIsAnsweredWithItsExerciseItsTaskAndItsActions() throws Exception {
        long exercise = data.typedExercise(run, "approved");
        data.head(exercise, 3, "2B", "Shoes", "Fill in the gaps.");
        data.share(exercise, "{\"bank\": [\"boots\", \"slippers\"]}");
        long task = data.task(exercise, "She wears ___ and ___.", TWO_GAPS, 4, 1);
        long onTask = data.flagOnTask(task, new Details("key_not_matched", "pending", "g10", "slippers", null));
        long onExercise = data.flagOnExercise(exercise, new Details("text_in_image", "pending", null, null, null));

        places().andExpect(content()
                .json(
                        """
                        {"pendingFlagCount": 2, "readyExerciseCount": 0, "places": [
                          {"id": "%2$s", "reason": "text_in_image", "checked": false, "actions": ["confirm", "exclude"],
                           "page": 3, "placeInTask": null, "originalValue": null, "exercise": %1$s,
                           "task": null, "content": null},
                          {"id": "%3$s", "reason": "key_not_matched", "checked": false, "actions": ["correct", "exclude"],
                           "page": 4, "placeInTask": "g10", "originalValue": "slippers", "exercise": %1$s,
                           "task": {"number": 1, "text": "She wears ___ and ___.", "body": %4$s},
                           "content": null}]}
                        """.formatted(
                                        """
                                {"id": "%s", "number": "2B", "title": "Shoes", "instruction": "Fill in the gaps.",
                                 "status": "approved", "hasType": true}
                                """.formatted(data.codeOfExercise(exercise)),
                                        data.codeOfFlag(onExercise),
                                        data.codeOfFlag(onTask),
                                        TWO_GAPS),
                        JsonCompareMode.STRICT));
    }

    @Test
    void anExtraAnswerOfTheKeyIsAPlaceOfItsOwnReasonThatCanBeConfirmed() throws Exception {
        long exercise = data.typedExercise(run, "draft");
        data.flagOnTask(data.task(exercise), new Details("key_not_matched", "pending", "g1", null, null));
        data.flagOnExercise(exercise, new Details("key_not_matched", "pending", null, "scarf", null));

        places().andExpect(jsonPath("$.places[*].reason").value(contains("key_answer_extra", "key_not_matched")))
                .andExpect(jsonPath("$.places[0].originalValue").value("scarf"))
                .andExpect(jsonPath("$.places[0].actions").value(contains("confirm", "exclude")))
                .andExpect(jsonPath("$.places[1].actions").value(contains("correct", "exclude")));
    }

    // Such an exercise can only be excluded, so its owner sees all that parsing kept of it. Its place is not counted.
    @Test
    void anExerciseWithoutATypeShowsAllThatParsingKept() throws Exception {
        long exercise = data.exercise(run, "draft");
        data.head(exercise, 5, null, null, "");
        data.share(exercise, "{\"bank\": [\"boots\"]}");
        data.task(exercise, "one", TWO_GAPS, 5, 1);
        data.task(exercise, "two", "{\"parts\": []}", 5, 2);
        String unknown = flagOnExercise(exercise, "type_not_recognized");
        long sharingNothing = data.exercise(run, "draft");
        data.head(sharingNothing, 6, null, null, "Do it.");
        flagOnExercise(sharingNothing, "type_not_recognized");

        places().andExpect(jsonPath("$.pendingFlagCount").value(0))
                .andExpect(jsonPath("$.places.length()").value(2))
                .andExpect(jsonPath("$.places[0].content.tasks[*].number").value(contains(1, 2)))
                .andExpect(jsonPath("$.places[1].content.tasks").isEmpty())
                .andExpect(jsonPath("$.places[1].content.sharedBody").value((Object) null))
                .andExpect(content().json("""
                        {"places": [
                          {"id": "%s", "actions": ["exclude"], "task": null,
                           "exercise": {"instruction": null, "hasType": false},
                           "content": {"sharedBody": {"bank": ["boots"]},
                                       "tasks": [{"number": 1, "text": "one", "body": %s},
                                                 {"number": 2, "text": "two", "body": {"parts": []}}]}},
                          {}]}
                        """.formatted(unknown, TWO_GAPS)));
    }

    // The database allows such a pair: the reason decides what is shown, and the number counts the place.
    @Test
    void aFlagThatSaysTheTypeIsNotRecognisedShowsTheContentOfAnExerciseWithATypeToo() throws Exception {
        long exercise = data.typedExercise(run, "draft");
        data.share(exercise, "{\"bank\": [\"boots\"]}");
        flagOnExercise(exercise, "type_not_recognized");

        places().andExpect(jsonPath("$.pendingFlagCount").value(1))
                .andExpect(jsonPath("$.places[0].actions").value(contains("exclude")))
                .andExpect(jsonPath("$.places[0].exercise.hasType").value(true))
                .andExpect(jsonPath("$.places[0].content.sharedBody.bank[0]").value("boots"));
    }

    // The author reads a checked place again. A closed flag of the author only keeps the old value of a free
    // correction.
    @Test
    void checkedPlacesStayInTheListAndFreeCorrectionsOfTheAuthorAreNotPlaces() throws Exception {
        long task = data.task(data.typedExercise(run, "draft"), "one", TWO_GAPS, 1, 1);
        String confirmed = place(task, new Details("multiple_answers", "confirmed", null, null, null));
        String corrected = place(task, new Details("key_not_matched", "corrected", null, "bots", null));
        place(task, new Details("multiple_answers", "corrected", null, "shoes", users.idOf("anna")));
        String reported = place(task, new Details("reported_as_wrong", "pending", null, null, users.idOf("anna")));
        place(task, new Details("reported_as_wrong", "corrected", null, null, users.idOf("anna")));
        String answered = place(task, new Details("reported_as_wrong", "confirmed", null, null, users.idOf("anna")));

        places().andExpect(jsonPath("$.pendingFlagCount").value(1))
                .andExpect(jsonPath("$.places[*].id").value(contains(confirmed, corrected, reported, answered)))
                .andExpect(jsonPath("$.places[*].checked").value(contains(true, true, false, true)))
                .andExpect(jsonPath("$.places[1].originalValue").value("bots"))
                .andExpect(jsonPath("$.places[1].actions").value(contains("correct", "exclude")));
    }

    @Test
    void thePlacesOfExcludedExercisesAndOfAnEarlierRunAreLeftOut() throws Exception {
        long excluded = data.typedExercise(run, "draft");
        flagOnExercise(excluded, "text_in_image");
        flagOnTask(data.task(excluded), "multiple_answers", null);
        data.exclude(excluded);
        long earlier = data.run(material, UPLOADED.minusSeconds(100), "completed");
        flagOnExercise(data.typedExercise(earlier, "draft"), "text_in_image");
        data.typedExercise(run, "draft");

        places().andExpect(content()
                .json("{\"pendingFlagCount\": 0, \"readyExerciseCount\": 1, \"places\": []}", JsonCompareMode.STRICT));
    }

    @Test
    void theNumberAndTheListAreReadFromOneSnapshot() throws Exception {
        long task = data.task(data.typedExercise(run, "draft"));
        long flag = data.flagOnTask(task, Details.of("multiple_answers", "pending"));
        String before = body(places());

        String during;
        // The owner locks the reasons: the answer has the number already and stops at the list.
        try (Connection connection = asOwner().getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            JdbcTemplate owning = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            owning.execute("LOCK TABLE core.flag_reason IN ACCESS EXCLUSIVE MODE");
            Future<ResultActions> answer = locks.meanwhile(this::places);
            locks.waitUntilWaiting(1);
            owning.update("UPDATE core.flag SET status = 'confirmed' WHERE id = ?", flag);
            connection.commit();
            during = body(answer.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS));
        }

        assertThat(during).isEqualTo(before);
        places().andExpect(jsonPath("$.pendingFlagCount").value(0))
                .andExpect(jsonPath("$.places[0].checked").value(true));
    }

    private String flagOnExercise(long exercise, String reason) {
        return data.codeOfFlag(data.flagOnExercise(exercise, Details.of(reason, "pending")));
    }

    private String flagOnTask(long task, String reason, String place) {
        return place(task, new Details(reason, "pending", place, null, null));
    }

    private String place(long task, Details details) {
        return data.codeOfFlag(data.flagOnTask(task, details));
    }

    private ResultActions places() throws Exception {
        return mockMvc.perform(get("/api/v1/materials/" + data.codeOf(material) + "/flagged-places")
                .cookie(anna));
    }

    private static String body(ResultActions answer) throws Exception {
        return answer.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }
}
