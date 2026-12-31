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

class MaterialExercisesIT extends IntegrationTestBase {

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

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
        users = new TestUsers(mockMvc, "material-exercises.test");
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

    // The second one is written first. Three flags of the first one count, two of them on one task.
    @Test
    void anExerciseIsAnsweredWithItsHeadingItsStateAndTheNumberOfItsPlaces() throws Exception {
        long approved = data.typedExercise(run, "approved");
        data.head(approved, 4, null, null, "");
        long draft = data.typedExercise(run, "draft");
        data.head(draft, 3, "2B", "Shoes", "Fill in the gaps.");
        data.flagOnExercise(draft, Details.of("text_in_image", "pending"));
        long task = data.task(draft);
        data.flagOnTask(task, Details.of("multiple_answers", "pending"));
        data.flagOnTask(task, Details.of("bank_word_repeated", "pending"));
        data.flagOnTask(task, Details.of("key_not_matched", "corrected"));

        exercises()
                .andExpect(status().isOk())
                .andExpect(content()
                        .json(
                                """
                        [{"id": "%s", "number": "2B", "title": "Shoes", "instruction": "Fill in the gaps.", "page": 3,
                          "status": "draft", "excluded": false, "type": "gap_bank", "pendingFlagCount": 3},
                         {"id": "%s", "number": null, "title": null, "instruction": null, "page": 4,
                          "status": "approved", "excluded": false, "type": "gap_bank", "pendingFlagCount": 0}]
                        """.formatted(data.codeOfExercise(draft), data.codeOfExercise(approved)),
                                JsonCompareMode.STRICT));
    }

    // Neither has a place to check, though both have a pending flag: the rule is the one of the report.
    @Test
    void anExcludedExerciseAndOneWithoutATypeAreListedWithoutPlaces() throws Exception {
        long excluded = data.typedExercise(run, "approved");
        data.flagOnExercise(excluded, Details.of("text_in_image", "pending"));
        data.exclude(excluded);
        long withoutAType = data.exercise(run, "draft");
        data.flagOnExercise(withoutAType, Details.of("type_not_recognized", "pending"));
        data.flagOnTask(data.task(withoutAType), Details.of("multiple_answers", "pending"));

        // The one with a task goes before the one without tasks, and both are on page 1.
        exercises()
                .andExpect(jsonPath("$[*].id")
                        .value(contains(data.codeOfExercise(withoutAType), data.codeOfExercise(excluded))))
                .andExpect(jsonPath("$[*].excluded").value(contains(false, true)))
                .andExpect(jsonPath("$[*].type").value(contains(null, "gap_bank")))
                .andExpect(jsonPath("$[*].status").value(contains("draft", "approved")))
                .andExpect(jsonPath("$[*].pendingFlagCount").value(contains(0, 0)));
    }

    @Test
    void theExercisesAreThoseOfTheShownRunInTheOrderOfTheDocument() throws Exception {
        data.typedExercise(data.run(material, UPLOADED.minusSeconds(100), "completed"), "draft");
        long low = data.typedExercise(run, "draft");
        data.task(low, "a", "{}", 1, 9);
        long high = data.typedExercise(run, "draft");
        data.task(high, "b", "{}", 1, 2);
        data.task(high, "c", "{}", 1, 30);
        // Its tasks stand in two columns: the second one is higher on the page than the first.
        long inColumns = data.typedExercise(run, "draft");
        data.task(inColumns, "d", "{}", 1, 5);
        data.task(inColumns, "e", "{}", 1, 1);
        long alsoWithoutTasks = data.typedExercise(run, "draft");
        long last = data.typedExercise(run, "draft");

        exercises()
                .andExpect(jsonPath("$[*].id")
                        .value(contains(
                                data.codeOfExercise(high),
                                data.codeOfExercise(inColumns),
                                data.codeOfExercise(low),
                                data.codeOfExercise(alsoWithoutTasks),
                                data.codeOfExercise(last))));
    }

    @Test
    void aMaterialWithoutExercisesHasAnEmptyList() throws Exception {
        exercises().andExpect(status().isOk()).andExpect(content().json("[]", JsonCompareMode.STRICT));
    }

    // A deleted material takes its exercises with it: at read committed the answer would be an empty list.
    @Test
    void theListBelongsToTheMomentAtWhichTheMaterialWasFound() throws Exception {
        data.typedExercise(run, "draft");
        String address = address();
        String before = body(exercises());

        String during;
        // The owner locks the types: the answer has found the material and its run and stops at the list.
        try (Connection connection = asOwner().getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            JdbcTemplate owning = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            owning.execute("LOCK TABLE core.exercise_type IN ACCESS EXCLUSIVE MODE");
            Future<ResultActions> answer =
                    locks.meanwhile(() -> mockMvc.perform(get(address).cookie(anna)));
            locks.waitUntilWaiting(1);
            owning.update("DELETE FROM core.material WHERE id = ?", material);
            connection.commit();
            during = body(answer.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS));
        }

        assertThat(during).isEqualTo(before);
        mockMvc.perform(get(address).cookie(anna)).andExpect(status().isNotFound());
    }

    private String address() {
        return "/api/v1/materials/" + data.codeOf(material) + "/exercises";
    }

    private static String body(ResultActions answer) throws Exception {
        return answer.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private ResultActions exercises() throws Exception {
        return mockMvc.perform(get(address()).cookie(anna));
    }
}
