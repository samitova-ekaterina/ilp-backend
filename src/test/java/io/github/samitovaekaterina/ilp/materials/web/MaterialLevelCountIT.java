package io.github.samitovaekaterina.ilp.materials.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.materials.LibraryData;
import io.github.samitovaekaterina.ilp.materials.service.MaterialLibrary;
import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class MaterialLevelCountIT extends IntegrationTestBase {

    private static final String COUNTS = "/api/v1/material-level-counts";

    private static final String MATERIALS = "/api/v1/materials";

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    private static final String[] LEVELS = {"A1", "A2", "B1", "B2", "C1", "C2", null};

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MaterialLibrary library;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private final LibraryData data = new LibraryData(asOwner());

    private TestUsers users;

    @BeforeEach
    void prepareTheUsers() {
        users = new TestUsers(mockMvc, "material-level-counts.test");
    }

    @AfterEach
    void removeTheUsersWithTheirMaterials() {
        users.removeAll();
    }

    @Test
    void aVisitorWhoIsNotSignedInIsAskedToSignIn() throws Exception {
        mockMvc.perform(get(COUNTS))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }

    @Test
    void aUserWithoutMaterialsGetsAnEmptyList() throws Exception {
        counts(users.learner("anna"), "")
                .andExpect(status().isOk())
                .andExpect(content().json("[]", JsonCompareMode.STRICT));
    }

    // Two authors, an archived material, materials without a level, a level without materials (B2).
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "''                 | A1 2, A2 1, B1 1, C1 1, C2 1, null 2",
                "?audience=students | A1 1, B1 1, C2 1, null 1",
                "?audience=self     | A1 1, A2 1, C1 1, null 1"
            })
    void theOwnMaterialsThatAreNotArchivedAreCountedByTheLevelFromTheLowestUp(String query, String expected)
            throws Exception {
        Cookie anna = users.learner("anna");
        writeTheLibraryOf(users.idOf("anna"));
        users.learner("boris");
        data.material(users.idOf("boris"), "Of Boris", "A1", "parsed", UPLOADED);
        data.placeInAnOwnCourse(data.material(users.idOf("boris"), "Of Boris too", "B2", "parsed", UPLOADED));

        String answer = counts(anna, query)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(pairs(answer)).isEqualTo(expected);
        // Each pair has its two fields and nothing else.
        assertThat(JsonPath.<List<Object>>read(answer, "$[*].*")).hasSize(2 * expected.split(", ").length);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?audience=students", "?audience=self"})
    void theNumbersAgreeWithTheListOfMaterials(String query) throws Exception {
        Cookie anna = users.learner("anna");
        writeTheLibraryOf(users.idOf("anna"));

        String counted = counts(anna, query).andReturn().getResponse().getContentAsString();
        String listed = mockMvc.perform(get(MATERIALS + query).cookie(anna))
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<Integer> numbers = JsonPath.read(counted, "$[*].count");
        assertThat(numbers.stream().mapToInt(Integer::intValue).sum())
                .isPositive()
                .isEqualTo(JsonPath.<Integer>read(listed, "$.page.totalElements"));
    }

    // The values go as values, with their real characters: in the text of an address MockMvc would encode them again.
    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                " ",
                "friends",
                "Students",
                "SELF",
                " self",
                "self ",
                "students,self",
                "self\n",
                "\r\nself",
                "self\u0000",
                "self\u200B",
                "self\u00A0",
                "\uFF53\uFF45\uFF4C\uFF46"
            })
    void anAudienceThatIsNoWordOfTheUploadIsRefusedWithItsField(String value) throws Exception {
        Cookie anna = users.learner("anna");
        writeTheLibraryOf(users.idOf("anna"));

        mockMvc.perform(get(COUNTS).queryParam("audience", value).cookie(anna))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                                {"code": "common.bad-request", "errors": [{"field": "audience", "code": "unknown"}]}
                                """));
    }

    @ParameterizedTest
    @CsvSource({"self, self", "students, self", "self, friends"})
    void anAudienceGivenTwiceIsRefusedWithItsField(String first, String second) throws Exception {
        mockMvc.perform(get(COUNTS).queryParam("audience", first, second).cookie(users.learner("anna")))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                                {"code": "common.bad-request", "errors": [{"field": "audience", "code": "unknown"}]}
                                """));
    }

    @Test
    void aParameterOfTheListChangesNothingHere() throws Exception {
        Cookie anna = users.learner("anna");
        writeTheLibraryOf(users.idOf("anna"));

        String usual = counts(anna, "").andReturn().getResponse().getContentAsString();

        counts(anna, "?sort=name&page=7&size=1")
                .andExpect(status().isOk())
                .andExpect(content().json(usual, JsonCompareMode.STRICT));
    }

    @Test
    void theNumbersTakeOneQueryHoweverManyMaterialsThereAre() throws Exception {
        users.learner("anna");
        Long owner = users.idOf("anna");
        data.material(owner, "Unit 0", "B1", "parsed", UPLOADED);

        assertThat(queriesOfTheCounting(owner, 1)).isEqualTo(1);

        for (int number = 1; number < 20; number++) {
            long material = data.material(owner, "Unit " + number, LEVELS[number % LEVELS.length], "parsed", UPLOADED);
            if (number % 2 == 0) {
                data.placeInAnOwnCourse(material);
            }
        }

        assertThat(queriesOfTheCounting(owner, LEVELS.length)).isEqualTo(1);
    }

    private ResultActions counts(Cookie session, String query) throws Exception {
        return mockMvc.perform(get(COUNTS + query).cookie(session));
    }

    // The answer in one line, in its order: "A1 2, B1 1, null 1".
    private static String pairs(String answer) {
        List<String> levels = JsonPath.read(answer, "$[*].level");
        List<Integer> numbers = JsonPath.read(answer, "$[*].count");
        StringBuilder line = new StringBuilder();
        for (int place = 0; place < levels.size(); place++) {
            line.append(place == 0 ? "" : ", ")
                    .append(levels.get(place))
                    .append(' ')
                    .append(numbers.get(place));
        }
        return line.toString();
    }

    // Written out of the order of the levels; for students: A1, B1, C2 and one without a level; the rest for oneself.
    private void writeTheLibraryOf(Long owner) {
        data.material(owner, "C2 for students", "C2", "parsed", UPLOADED);
        data.material(owner, "No level, for students", null, "processing", UPLOADED);
        data.placeInAnOwnCourse(data.material(owner, "C1 for myself", "C1", "not_parsed", UPLOADED));
        data.material(owner, "A1 for students", "A1", "parsed", UPLOADED);
        data.placeInAnOwnCourse(data.material(owner, "No level, for myself", null, "parsed", UPLOADED));
        data.placeInAnOwnCourse(data.material(owner, "A2 for myself", "A2", "parsed", UPLOADED));
        data.material(owner, "B1 for students", "B1", "text_not_extracted", UPLOADED);
        data.placeInAnOwnCourse(data.material(owner, "A1 for myself", "A1", "parsed", UPLOADED));
        data.archive(data.material(owner, "B2, archived", "B2", "parsed", UPLOADED));
        data.archive(data.material(owner, "A1, archived", "A1", "parsed", UPLOADED));
    }

    private long queriesOfTheCounting(Long owner, int levels) {
        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean before = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            assertThat(library.ownMaterialsByLevel(owner, null)).hasSize(levels);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(before);
        }
    }
}
