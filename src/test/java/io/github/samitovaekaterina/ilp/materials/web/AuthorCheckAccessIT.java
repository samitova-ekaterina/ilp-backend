package io.github.samitovaekaterina.ilp.materials.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.materials.LibraryData;
import io.github.samitovaekaterina.ilp.materials.LibraryData.Details;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Who may read and change one exercise and its places, for every address of them. */
class AuthorCheckAccessIT extends IntegrationTestBase {

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    private static final String BODY = "{\"parts\": [{\"id\": \"g1\", \"key\": [\"boots\"], \"isExample\": false}]}";

    @Autowired
    private MockMvc mockMvc;

    private final LibraryData data = new LibraryData(asOwner());

    private TestUsers users;

    @BeforeEach
    void prepareTheUsers() {
        users = new TestUsers(mockMvc, "author-check-access.test");
    }

    @AfterEach
    void removeTheUsersWithTheirMaterials() {
        users.removeAll();
    }

    /** An address with the name of its refusal and its status for the owner. */
    enum Address {
        READING("exercise.not-found", 200),
        CORRECTION("exercise.not-found", 200),
        CONFIRMATION("flag.not-found", 204),
        EXCLUSION("exercise.not-found", 204),
        RETURN("exercise.not-found", 204);

        private final String missing;

        private final int done;

        Address(String missing, int done) {
            this.missing = missing;
            this.done = done;
        }
    }

    /** A row with its own value for addresses: an exercise and a flag of it. */
    private record Target(String exercise, String flag) {}

    @ParameterizedTest
    @EnumSource
    void aVisitorWhoIsNotSignedInIsAskedToSignIn(Address address) throws Exception {
        users.learner("anna");

        ask(address, targetOf("anna", "parsed", "completed"), null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }

    // A material for the learner alone is checked by the learner, one for students by the teacher.
    @ParameterizedTest
    @EnumSource
    void aLearnerAndATeacherEachCheckTheirOwn(Address address) throws Exception {
        Cookie anna = users.learner("anna");
        Cookie vera = users.onlyTeacher("vera");

        ask(address, targetOf("anna", "parsed", "completed"), anna).andExpect(status().is(address.done));
        ask(address, targetOf("vera", "parsed", "completed"), vera).andExpect(status().is(address.done));
    }

    // One of another user, of an archived material, of an earlier run, of a material parsed anew and none at all.
    @ParameterizedTest
    @EnumSource
    void whatIsNotShownToTheUserIsAnsweredTheSameAsAMissingOneAndStaysAsItWas(Address address) throws Exception {
        Cookie anna = users.learner("anna");
        users.learner("boris");
        Target ofBoris = targetOf("boris", "parsed", "completed");
        Target archived = targetOf("anna", "parsed", "completed");
        asOwner()
                .update(
                        "UPDATE core.material SET archived_at = uploaded_at WHERE id = (SELECT r.material_id"
                                + " FROM core.exercise e JOIN core.parsing_run r ON r.id = e.parsing_run_id"
                                + " WHERE e.public_code = ?)",
                        archived.exercise());
        Target parsedAnew = targetOf("anna", "processing", "completed");
        Target ofAFailedRun = targetOf("anna", "parsed", "failed");
        long twice = data.material(users.idOf("anna"), "Unit 7", "B1", "parsed", UPLOADED);
        Target ofAnEarlierRun = targetOf(data.run(twice, UPLOADED, "completed"));
        data.run(twice, UPLOADED.plusSeconds(60), "completed");

        Map<String, Object> ofAnother = refusal(address, ofBoris, anna);

        assertThat(ofAnother).containsEntry("code", address.missing);
        for (Target target : List.of(
                archived,
                parsedAnew,
                ofAFailedRun,
                ofAnEarlierRun,
                new Target("ZZZZZZZZZZ", "ZZZZZZZZZZ"),
                new Target("short", "short"))) {
            assertThat(refusal(address, target, anna)).as("%s", target).isEqualTo(ofAnother);
        }
        assertThat(asOwner()
                        .queryForList(
                                "SELECT DISTINCT status FROM core.flag WHERE public_code = ANY (?)",
                                String.class,
                                (Object) new String[] {
                                    ofBoris.flag(), archived.flag(), parsedAnew.flag(), ofAnEarlierRun.flag()
                                }))
                .containsExactly("pending");
    }

    @Test
    void aTaskNumberThatTheExerciseDoesNotHaveIsMissing() throws Exception {
        Cookie anna = users.learner("anna");
        Target own = targetOf("anna", "parsed", "completed");

        for (int number : List.of(0, -1, 2)) {
            users.send(
                            patch("/api/v1/exercises/" + own.exercise() + "/tasks/" + number),
                            anna,
                            Map.of("parts", List.of(Map.of("id", "g1", "isExample", true))))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("exercise.not-found"));
        }
    }

    private Target targetOf(String name, String processing, String outcome) {
        long material = data.material(users.idOf(name), "Unit 5", "B1", processing, UPLOADED);
        return targetOf(data.run(material, UPLOADED, outcome));
    }

    private Target targetOf(long run) {
        long exercise = data.typedExercise(run, "draft");
        long task = data.task(exercise, "She wears ___.", BODY, 1, 1);
        long flag = data.flagOnTask(task, Details.of("multiple_answers", "pending"));
        return new Target(data.codeOfExercise(exercise), data.codeOfFlag(flag));
    }

    private ResultActions ask(Address address, Target target, Cookie session) throws Exception {
        return switch (address) {
            case READING -> users.send(get("/api/v1/exercises/" + target.exercise()), session, null);
            case CORRECTION ->
                users.send(
                        patch("/api/v1/exercises/" + target.exercise() + "/tasks/1"),
                        session,
                        Map.of("parts", List.of(Map.of("id", "g1", "isExample", true))));
            case CONFIRMATION -> users.send(post("/api/v1/flags/" + target.flag() + "/confirmation"), session, null);
            case EXCLUSION -> users.send(put("/api/v1/exercises/" + target.exercise() + "/exclusion"), session, null);
            case RETURN -> users.send(delete("/api/v1/exercises/" + target.exercise() + "/exclusion"), session, null);
        };
    }

    // The address and the number of the request are the only fields that may differ.
    private Map<String, Object> refusal(Address address, Target target, Cookie session) throws Exception {
        String answer = ask(address, target, session)
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse()
                .getContentAsString();
        Map<String, Object> fields = JsonPath.read(answer, "$");
        fields.remove("instance");
        fields.remove("requestId");
        return fields;
    }
}
