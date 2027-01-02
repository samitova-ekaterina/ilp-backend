package io.github.samitovaekaterina.ilp.practice.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestLocks;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.LibraryData;
import io.github.samitovaekaterina.ilp.practice.service.Attempt;
import io.github.samitovaekaterina.ilp.practice.service.Attempts;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;

@ExtendWith(OutputCaptureExtension.class)
class AttemptIT extends IntegrationTestBase {

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    private static final String BANK =
            "{\"bank\": [{\"id\": \"w1\", \"text\": \"scarf\"}, {\"id\": \"w2\", \"text\": \"boots\"},"
                    + " {\"id\": \"w3\", \"text\": \"belt\"}]}";

    // The second answer of each key is in no bank, so it can reach the learner from the key only.
    private static final String EXAMPLE_AND_TWO_GAPS = "{\"parts\": ["
            + "{\"id\": \"g1\", \"key\": [\"scarf\", \"shawl\"], \"position\": 7, \"isExample\": true},"
            + " {\"id\": \"g2\", \"key\": [\"boots\", \"wellies\"], \"position\": 15, \"isExample\": false},"
            + " {\"id\": \"g3\", \"key\": [\"belt\", \"sash\"], \"isExample\": false}]}";

    private static final String GAP =
            "{\"parts\": [{\"id\": \"g1\", \"key\": [\"boots\"], \"position\": 4, \"isExample\": false}]}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private Attempts attempts;

    private final LibraryData data = new LibraryData(asOwner());

    private TestUsers users;

    private TestLocks locks;

    private Cookie ben;

    private long exercise;

    private long first;

    @BeforeEach
    void aLearnerWithOneTaskInTheOwnCourse() throws Exception {
        users = new TestUsers(mockMvc, "attempt.test");
        locks = new TestLocks(transactionManager);
        ben = users.learner("ben");
        long material = data.material(users.idOf("ben"), "English File", "A2", "parsed", UPLOADED);
        data.placeInAnOwnCourse(material);
        data.selfDirectedLink(material);
        exercise = data.typedExercise(data.run(material, UPLOADED, "completed"), "approved");
        data.head(exercise, 1, "3", "Clothes", "Complete the sentences.");
        data.share(exercise, BANK);
        first = data.task(exercise, "I wear a ___ and ___.", EXAMPLE_AND_TWO_GAPS, 1, 1);
    }

    @AfterEach
    void removeTheUsers() {
        locks.close();
        users.removeAll();
    }

    // Compared as a whole: a field that should not be there, such as a key, breaks the comparison.
    @Test
    void theNextTaskIsGivenWithItsWordingAndBankAndWithoutItsKey() throws Exception {
        String given = start(ben)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/attempts/current"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String id = asOwner().queryForObject("SELECT public_code FROM core.task_issue", String.class);
        Instant issuedAt = asOwner()
                .queryForObject("SELECT issued_at FROM core.task_issue", Timestamp.class)
                .toInstant();

        current(ben)
                .andExpect(status().isOk())
                .andExpect(content().json(given, JsonCompareMode.STRICT))
                .andExpect(content()
                        .json("""
                                {"id": "%s", "issuedAt": "%s",
                                 "exercise": {"id": "%s", "type": "gap_bank", "instruction": "Complete the sentences.",
                                  "bank": [{"id": "w1", "text": "scarf"}, {"id": "w2", "text": "boots"},
                                   {"id": "w3", "text": "belt"}]},
                                 "task": {"number": 1, "text": "I wear a ___ and ___.",
                                  "parts": [{"id": "g1", "position": 7, "value": "scarf"},
                                   {"id": "g2", "position": 15, "value": null},
                                   {"id": "g3", "position": null, "value": null}]}}
                                """.formatted(id, issuedAt, data.codeOfExercise(exercise)), JsonCompareMode.STRICT));
        assertThat(given).doesNotContain("shawl", "wellies", "sash", "key");
    }

    @Test
    void theNextTaskIsRefusedWhileOneIsOpen() throws Exception {
        start(ben).andExpect(status().isCreated());

        start(ben)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("practice.attempt-already-open"));

        assertThat(closings()).containsExactly("open");
    }

    @Test
    void aLearnerWithoutTasksGetsAnEmptyAnswerAndHasNoOpenAttempt() throws Exception {
        Cookie carla = users.learner("carla");

        start(carla).andExpect(status().isNoContent()).andExpect(content().string(""));

        current(carla)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("practice.attempt-not-found"));
    }

    // Carla asks while the attempt of Ben is open: first without tasks, then with an own one. Then they change places.
    @Test
    void anAttemptBelongsToItsLearnerAlone() throws Exception {
        Cookie carla = users.learner("carla");
        start(ben).andExpect(status().isCreated());
        Map<String, Object> ofBen = openAttemptOf("ben");

        current(carla).andExpect(status().isNotFound());
        start(carla).andExpect(status().isNoContent());
        assertThat(openAttemptOf("ben")).isEqualTo(ofBen);

        long material = data.material(users.idOf("carla"), "English File", "A2", "parsed", UPLOADED);
        data.placeInAnOwnCourse(material);
        data.selfDirectedLink(material);
        long own = data.task(
                data.typedExercise(data.run(material, UPLOADED, "completed"), "approved"), "My ___.", GAP, 1, 1);
        start(carla)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.task.text").value("My ___."));
        Map<String, Object> ofCarla = openAttemptOf("carla");
        assertThat(ofCarla).containsEntry("task_id", own);
        assertThat(openAttemptOf("ben")).isEqualTo(ofBen);

        data.exclude(exercise);
        start(ben).andExpect(status().isNoContent());
        assertThat(closings()).containsExactly("withdrawn");
        assertThat(openAttemptOf("carla")).isEqualTo(ofCarla);
    }

    @Test
    void aUserWhoTeachesAndLearnsIsLetIn() throws Exception {
        Cookie both = users.teacher("emma");

        start(both).andExpect(status().isNoContent());
        current(both).andExpect(status().isNotFound());
    }

    @Test
    void aVisitorIsAskedToSignIn() throws Exception {
        start(null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
        current(null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }

    @Test
    void readingAnAttemptWhoseTaskIsHiddenChangesNothing() throws Exception {
        start(ben).andExpect(status().isCreated());
        data.exclude(exercise);

        current(ben)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("practice.attempt-not-found"));

        assertThat(closings()).containsExactly("open");
    }

    @Test
    void anAttemptWhoseTaskIsShownAgainStaysOpen() throws Exception {
        start(ben).andExpect(status().isCreated());
        Map<String, Object> open = openAttemptOf("ben");
        data.exclude(exercise);
        current(ben).andExpect(status().isNotFound());
        asOwner().update("UPDATE core.exercise SET excluded_at = NULL WHERE id = ?", exercise);

        start(ben).andExpect(status().isConflict());

        current(ben).andExpect(status().isOk());
        assertThat(openAttemptOf("ben")).isEqualTo(open);
    }

    // The author excludes the exercise after the attempt is found: read at another moment, its task would be missing.
    @Test
    void theOpenAttemptAndItsTaskAreReadAsOfOneMoment() throws Exception {
        start(ben).andExpect(status().isCreated());
        String before = body(current(ben));

        String during;
        // The owner locks the types: the answer has found the attempt and its learning link and stops at the task.
        try (Connection connection = asOwner().getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            JdbcTemplate owning = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            owning.execute("LOCK TABLE core.exercise_type IN ACCESS EXCLUSIVE MODE");
            Future<ResultActions> answer = locks.meanwhile(() -> current(ben));
            locks.waitUntilWaiting(1);
            owning.update("UPDATE core.exercise SET excluded_at = now() WHERE id = ?", exercise);
            connection.commit();
            during = body(answer.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS));
        }

        assertThat(during).isEqualTo(before);
        current(ben).andExpect(status().isNotFound());
    }

    @Test
    void anAttemptWhoseTaskBecameAnExampleIsClosedAndTheNextTaskIsGiven() throws Exception {
        long second = data.task(exercise, "My ___ are new.", GAP, 1, 2);
        start(ben).andExpect(status().isCreated());
        makeTheFirstAnExample();

        start(ben)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.task.number").value(2));

        assertThat(closings()).containsExactly("withdrawn", "open");
        assertThat(asOwner().queryForObject("SELECT task_id FROM core.task_issue WHERE closed_at IS NULL", Long.class))
                .isEqualTo(second);
    }

    @Test
    void anAttemptWhoseTaskIsHiddenIsClosedAlsoWhenNoOtherTaskIsLeft() throws Exception {
        start(ben).andExpect(status().isCreated());
        data.exclude(exercise);

        start(ben).andExpect(status().isNoContent());

        assertThat(closings()).containsExactly("withdrawn");
    }

    @Test
    void ofTwoRequestsAtOnceOneGetsTheTaskAndTheOtherIsRefused() throws Exception {
        Long learner = users.idOf("ben");
        Future<?> one = locks.holdTheRowAfter(() -> attempts.start(learner));
        Future<Optional<Attempt>> other = locks.meanwhile(() -> attempts.start(learner));
        locks.waitUntilWaiting(1);

        locks.letTheFirstFinish();

        one.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        assertRefusedAsAlreadyOpen(other);
        assertThat(closings()).containsExactly("open");
    }

    @Test
    void ofTwoRequestsThatCloseOneAttemptOneGetsTheNextTaskAndTheOtherIsRefused() throws Exception {
        data.task(exercise, "My ___ are new.", GAP, 1, 2);
        Long learner = users.idOf("ben");
        attempts.start(learner);
        makeTheFirstAnExample();
        Future<?> one = locks.holdTheRowAfter(() -> attempts.start(learner));
        Future<Optional<Attempt>> other = locks.meanwhile(() -> attempts.start(learner));
        locks.waitUntilWaiting(1);

        locks.letTheFirstFinish();

        one.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        assertRefusedAsAlreadyOpen(other);
        assertThat(closings()).containsExactly("withdrawn", "open");
    }

    @Test
    void ofTwoRequestsThatCloseTheLastAttemptBothGetNothing() throws Exception {
        Long learner = users.idOf("ben");
        attempts.start(learner);
        data.exclude(exercise);
        Future<?> one = locks.holdTheRowAfter(() -> attempts.start(learner));
        Future<Optional<Attempt>> other = locks.meanwhile(() -> attempts.start(learner));
        locks.waitUntilWaiting(1);

        locks.letTheFirstFinish();

        one.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        assertThat(other.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS)).isEmpty();
        assertThat(closings()).containsExactly("withdrawn");
    }

    @Test
    void neitherTheTaskNorItsAnswersNorTheBankGetIntoTheLog(CapturedOutput output) throws Exception {
        start(ben).andExpect(status().isCreated());
        current(ben).andExpect(status().isOk());
        start(ben).andExpect(status().isConflict());

        assertThat(output.getAll()).doesNotContain("I wear a", "wellies", "belt");
    }

    private static void assertRefusedAsAlreadyOpen(Future<?> request) {
        assertThatThrownBy(() -> request.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .cause()
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.ATTEMPT_ALREADY_OPEN));
    }

    private void makeTheFirstAnExample() {
        asOwner().update("UPDATE core.task SET body = ?::jsonb WHERE id = ?", GAP.replace("false", "true"), first);
    }

    // The attempts in the order they were given: how each was closed, or the word open.
    private List<String> closings() {
        return asOwner()
                .queryForList(
                        "SELECT coalesce(close_reason, 'open') FROM core.task_issue WHERE learner_user_id = ? ORDER BY id",
                        String.class,
                        users.idOf("ben"));
    }

    private Map<String, Object> openAttemptOf(String name) {
        return asOwner()
                .queryForMap(
                        "SELECT * FROM core.task_issue WHERE closed_at IS NULL AND learner_user_id = ?",
                        users.idOf(name));
    }

    private static String body(ResultActions answer) throws Exception {
        return answer.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private ResultActions start(Cookie session) throws Exception {
        return users.send(post("/api/v1/attempts"), session, null);
    }

    private ResultActions current(Cookie session) throws Exception {
        return users.send(get("/api/v1/attempts/current"), session, null);
    }
}
