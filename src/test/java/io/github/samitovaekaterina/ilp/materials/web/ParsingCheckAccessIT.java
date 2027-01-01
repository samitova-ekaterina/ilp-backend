package io.github.samitovaekaterina.ilp.materials.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.materials.LibraryData;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

class ParsingCheckAccessIT extends IntegrationTestBase {

    private static final String REPORT = "parsing-report";

    private static final String PLACES = "flagged-places";

    private static final String EXERCISES = "exercises";

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    @Autowired
    private MockMvc mockMvc;

    private final LibraryData data = new LibraryData(asOwner());

    private TestUsers users;

    @BeforeEach
    void prepareTheUsers() {
        users = new TestUsers(mockMvc, "parsing-check-access.test");
    }

    @AfterEach
    void removeTheUsersWithTheirMaterials() {
        users.removeAll();
    }

    @ParameterizedTest
    @ValueSource(strings = {REPORT, PLACES, EXERCISES})
    void aVisitorWhoIsNotSignedInIsAskedToSignIn(String part) throws Exception {
        users.learner("anna");

        mockMvc.perform(get(address(parsedMaterialOf("anna"), part)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }

    // A material for the learner alone is checked by the learner, one for students by the teacher.
    @ParameterizedTest
    @ValueSource(strings = {REPORT, PLACES, EXERCISES})
    void aLearnerAndATeacherEachReadTheirOwn(String part) throws Exception {
        Cookie anna = users.learner("anna");
        Cookie vera = users.onlyTeacher("vera");

        mockMvc.perform(get(address(parsedMaterialOf("anna"), part)).cookie(anna))
                .andExpect(status().isOk());
        mockMvc.perform(get(address(parsedMaterialOf("vera"), part)).cookie(vera))
                .andExpect(status().isOk());
    }

    // The one of Boris is still processed: its status must not show through the refusal either.
    @ParameterizedTest
    @ValueSource(strings = {REPORT, PLACES, EXERCISES})
    void aMaterialOfAnotherUserAnArchivedOneAndAMissingOneAreAnsweredTheSame(String part) throws Exception {
        Cookie anna = users.learner("anna");
        users.learner("boris");
        String ofBoris = data.codeOf(data.material(users.idOf("boris"), "Unit 1", "B1", "processing", UPLOADED));
        long archived = data.material(users.idOf("anna"), "Unit 2", "B1", "parsed", UPLOADED);
        data.run(archived, UPLOADED, "completed");
        data.archive(archived);

        Map<String, Object> ofAnother = refusal(anna, ofBoris, part);

        assertThat(ofAnother).containsEntry("code", "material.not-found");
        for (String code : List.of(data.codeOf(archived), "ZZZZZZZZZZ", ofBoris.toLowerCase(), "short")) {
            assertThat(refusal(anna, code, part)).isEqualTo(ofAnother);
        }
    }

    // The own material: one of another user is answered 404 also when the letters are not told apart.
    @ParameterizedTest
    @ValueSource(strings = {REPORT, PLACES, EXERCISES})
    void aCodeWithASmallLetterIsNotTheCodeOfTheOwnMaterial(String part) throws Exception {
        Cookie anna = users.learner("anna");
        asOwner()
                .update(
                        "UPDATE core.material SET public_code = '23456789AB' WHERE public_code = ?",
                        parsedMaterialOf("anna"));

        mockMvc.perform(get(address("23456789AB", part)).cookie(anna)).andExpect(status().isOk());
        mockMvc.perform(get(address("23456789aB", part)).cookie(anna))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("material.not-found"));
    }

    @ParameterizedTest
    @ValueSource(strings = {REPORT, PLACES, EXERCISES})
    void aMaterialThatIsStillProcessedHasNothingToCheckYet(String part) throws Exception {
        Cookie anna = users.learner("anna");
        long material = data.material(users.idOf("anna"), "Unit 5", "B1", "processing", UPLOADED);
        data.run(material, UPLOADED, null);

        mockMvc.perform(get(address(data.codeOf(material), part)).cookie(anna))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("material.not-parsed"));
    }

    private String parsedMaterialOf(String name) {
        long material = data.material(users.idOf(name), "Unit 5", "B1", "parsed", UPLOADED);
        data.run(material, UPLOADED, "completed");
        return data.codeOf(material);
    }

    private static String address(String code, String part) {
        return "/api/v1/materials/" + code + "/" + part;
    }

    // The address and the number of the request are the only fields that may differ.
    private Map<String, Object> refusal(Cookie session, String code, String part) throws Exception {
        String answer = mockMvc.perform(get(address(code, part)).cookie(session))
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
