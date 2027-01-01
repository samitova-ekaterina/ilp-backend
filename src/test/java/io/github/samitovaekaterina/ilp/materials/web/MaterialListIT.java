package io.github.samitovaekaterina.ilp.materials.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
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
import io.github.samitovaekaterina.ilp.materials.service.LibraryQuery;
import io.github.samitovaekaterina.ilp.materials.service.MaterialLibrary;
import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;
import org.hamcrest.Matcher;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;

class MaterialListIT extends IntegrationTestBase {

    private static final String MATERIALS = "/api/v1/materials";

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    private static final String[] LEVELS = {"A1", "A2", "B1", "B2", "C1", "C2", null};

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MaterialLibrary library;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final LibraryData data = new LibraryData(asOwner());

    private TestUsers users;

    private TestLocks locks;

    @BeforeEach
    void prepareTheUsers() {
        users = new TestUsers(mockMvc, "material-list.test");
        locks = new TestLocks(transactionManager);
    }

    @AfterEach
    void removeTheUsersWithTheirMaterials() {
        locks.close();
        users.removeAll();
    }

    @Test
    void aVisitorWhoIsNotSignedInIsAskedToSignIn() throws Exception {
        mockMvc.perform(get(MATERIALS))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }

    @Test
    void aUserWithoutMaterialsGetsAnEmptyPage() throws Exception {
        list(users.learner("anna"), "")
                .andExpect(status().isOk())
                .andExpect(content().json("""
                                {"content": [], "page": {"size": 20, "number": 0, "totalElements": 0, "totalPages": 0}}
                                """, JsonCompareMode.STRICT));
    }

    @Test
    void aRowHasEveryFieldAndTheNumbersOfTheLastCompletedRun() throws Exception {
        Cookie anna = users.learner("anna");
        long material = data.material(users.idOf("anna"), "Unit 5", "B1", "parsed", UPLOADED);
        long run = data.run(material, UPLOADED.plusSeconds(60), "completed");
        long draft = data.typedExercise(run, "draft");
        long approved = data.typedExercise(run, "approved");
        data.exclude(data.exercise(run, "draft"));
        data.flagOnExercise(draft, "pending");
        data.flagOnTask(data.task(draft), "pending");
        data.flagOnTask(data.task(draft), "confirmed");
        data.flagOnTask(data.task(approved), "corrected");
        data.flagOnExercise(approved, "confirmed");

        list(anna, "")
                .andExpect(status().isOk())
                .andExpect(content().json("""
                                {"content": [{"id": "%s", "name": "Unit 5", "level": "B1", "status": "parsed",
                                              "state": null, "outcome": null, "exerciseCount": 3,
                                              "pendingFlagCount": 2, "approvedExerciseCount": 1, "canDelete": false}],
                                 "page": {"size": 20, "number": 0, "totalElements": 1, "totalPages": 1}}
                                """.formatted(data.codeOf(material)), JsonCompareMode.STRICT));
    }

    // Whoever placed a flag; an approved exercise may have pending ones too.
    @Test
    void aPlaceToCheckIsAPendingFlagOnAnExerciseThatHasATypeAndIsNotExcluded() throws Exception {
        Cookie anna = users.learner("anna");
        Long owner = users.idOf("anna");
        long material = data.material(owner, "Unit 5", "B1", "parsed", UPLOADED);
        long run = data.run(material, UPLOADED, "completed");
        long approved = data.typedExercise(run, "approved");
        data.flagOnExercise(approved, "pending");
        data.flagOnTask(data.task(approved), new Details("reported_as_wrong", "pending", null, null, owner));
        data.flagOnTask(data.task(data.typedExercise(run, "draft")), "pending");
        long excluded = data.typedExercise(run, "draft");
        data.flagOnExercise(excluded, "pending");
        data.flagOnTask(data.task(excluded), "pending");
        data.exclude(excluded);
        long withoutAType = data.exercise(run, "draft");
        data.flagOnExercise(withoutAType, "pending");
        data.flagOnTask(data.task(withoutAType), "pending");

        list(anna, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].exerciseCount").value(4))
                .andExpect(jsonPath("$.content[0].pendingFlagCount").value(3));
    }

    // Drafts, an approved exercise, one excluded after its approval, a material that is processed, one not parsed.
    @Test
    void aMaterialCanBeDeletedWhenItIsNotProcessedAndNoExerciseOfItWasEverApproved() throws Exception {
        Cookie anna = users.learner("anna");
        Long owner = users.idOf("anna");
        long drafts = data.material(owner, "Drafts", "A1", "parsed", UPLOADED);
        data.exercise(data.run(drafts, UPLOADED, "completed"), "draft");
        long approved = data.material(owner, "Approved", "A2", "parsed", UPLOADED);
        data.exercise(data.run(approved, UPLOADED, "completed"), "approved");
        long excluded = data.material(owner, "Excluded after approval", "B1", "parsed", UPLOADED);
        data.exclude(data.exercise(data.run(excluded, UPLOADED, "completed"), "approved"));
        data.material(owner, "Processed", "B2", "processing", UPLOADED);
        long failed = data.material(owner, "Not parsed", "C1", "not_parsed", UPLOADED);
        data.run(failed, UPLOADED, "failed");
        data.material(owner, "Without text", "C2", "text_not_extracted", UPLOADED);

        list(anna, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name")
                        .value(contains(
                                "Drafts",
                                "Approved",
                                "Excluded after approval",
                                "Processed",
                                "Not parsed",
                                "Without text")))
                .andExpect(jsonPath("$.content[*].canDelete").value(contains(true, false, false, false, true, true)))
                .andExpect(jsonPath("$.content[*].exerciseCount").value(contains(1, 1, 1, 0, 0, 0)))
                .andExpect(jsonPath("$.content[*].approvedExerciseCount").value(contains(0, 1, 0, 0, 0, 0)))
                .andExpect(jsonPath("$.content[*].state").value(onlyAt(3, "queued")))
                .andExpect(jsonPath("$.content[*].outcome").value(onlyAt(4, "failed")));
    }

    // Two materials of one name, three statuses, five places by the level, later runs of another user.
    @Test
    void everyRowIsItsOwnMaterialInBothOrdersAndItsReadingTellsTheSameStateAndOutcome() throws Exception {
        Cookie anna = users.learner("anna");
        Long owner = users.idOf("anna");
        String queued = data.codeOf(data.material(owner, "Twin", "A1", "processing", UPLOADED));
        long begun = data.material(owner, "Twin", "A2", "processing", UPLOADED);
        data.placeInAnOwnCourse(begun);
        data.run(begun, UPLOADED.plusSeconds(60), null);
        long failed = data.material(owner, "Failed", "B1", "not_parsed", UPLOADED);
        data.run(failed, UPLOADED.plusSeconds(60), "failed");
        long timedOut = data.material(owner, "Timed out", "B2", "not_parsed", UPLOADED);
        data.run(timedOut, UPLOADED.plusSeconds(120), "timed_out");
        String noLevel = data.codeOf(data.material(owner, "No level", null, "text_not_extracted", UPLOADED));
        // Begun after every run of Anna: a row that took the last run of all, or any run that goes, would show these.
        users.learner("boris");
        long ofBoris = data.material(users.idOf("boris"), "Of Boris", "B1", "processing", UPLOADED);
        data.run(ofBoris, UPLOADED.plusSeconds(800), "completed");
        data.run(ofBoris, UPLOADED.plusSeconds(900), null);
        List<String> rows = List.of(
                row(queued, "Twin", "\"A1\"", "processing", "\"queued\"", "null", false),
                row(data.codeOf(begun), "Twin", "\"A2\"", "processing", "\"parsing\"", "null", false),
                row(data.codeOf(failed), "Failed", "\"B1\"", "not_parsed", "null", "\"failed\"", true),
                row(data.codeOf(timedOut), "Timed out", "\"B2\"", "not_parsed", "null", "\"timed_out\"", true));
        String last = row(noLevel, "No level", "null", "text_not_extracted", "null", "null", true);

        list(anna, "").andExpect(status().isOk()).andExpect(content().json(answer(rows, last), JsonCompareMode.STRICT));
        list(anna, "?sort=level,desc")
                .andExpect(status().isOk())
                .andExpect(content().json(answer(rows.reversed(), last), JsonCompareMode.STRICT));
        for (String row : rows) {
            String code = JsonPath.read(row, "$.id");
            mockMvc.perform(get(MATERIALS + "/" + code).cookie(anna))
                    .andExpect(status().isOk())
                    .andExpect(content()
                            .json(JsonPath.parse(row)
                                    .delete("$.exerciseCount")
                                    .delete("$.pendingFlagCount")
                                    .delete("$.approvedExerciseCount")
                                    .delete("$.canDelete")
                                    .jsonString()));
        }
    }

    @Test
    void theNumbersAreThoseOfTheCompletedRunBegunLastAndAnApprovalInAnyRunForbidsTheDeletion() throws Exception {
        Cookie anna = users.learner("anna");
        long material = data.material(users.idOf("anna"), "Unit 5", "B1", "not_parsed", UPLOADED);
        // Written first and begun last: the number of a row does not tell which run is the last.
        long shown = data.run(material, UPLOADED.plusSeconds(200), "completed");
        long earlier = data.run(material, UPLOADED.plusSeconds(100), "completed");
        data.run(material, UPLOADED.plusSeconds(300), "failed");
        data.flagOnExercise(data.typedExercise(shown, "draft"), "pending");
        data.exercise(shown, "draft");
        long old = data.typedExercise(earlier, "approved");
        data.flagOnExercise(old, "pending");
        data.flagOnTask(data.task(old), "pending");
        data.exercise(earlier, "draft");
        data.exercise(earlier, "draft");

        list(anna, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].outcome").value("failed"))
                .andExpect(jsonPath("$.content[0].exerciseCount").value(2))
                .andExpect(jsonPath("$.content[0].pendingFlagCount").value(1))
                .andExpect(jsonPath("$.content[0].approvedExerciseCount").value(0))
                .andExpect(jsonPath("$.content[0].canDelete").value(false));
    }

    @Test
    void ofTwoCompletedRunsBegunAtTheSameMomentTheOneWrittenLastIsShown() throws Exception {
        Cookie anna = users.learner("anna");
        long material = data.material(users.idOf("anna"), "Unit 5", "B1", "parsed", UPLOADED);
        data.exercise(data.run(material, UPLOADED, "completed"), "draft");
        long shown = data.run(material, UPLOADED, "completed");
        data.exercise(shown, "draft");
        data.exercise(shown, "draft");

        list(anna, "").andExpect(jsonPath("$.content[0].exerciseCount").value(2));
    }

    @Test
    void theMaterialsGoFromTheLowestLevelUpAndThoseWithoutALevelLast() throws Exception {
        Cookie anna = users.learner("anna");
        writeTheMaterialsOfEveryLevelOutOfOrder(users.idOf("anna"));

        // Inside a level: the one uploaded last first, and of two uploaded together the one saved last.
        for (String sort : List.of("", "?sort=level,asc")) {
            list(anna, sort)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].name")
                            .value(contains(
                                    "A1",
                                    "A2",
                                    "B1 newest",
                                    "B1 saved last",
                                    "B1 saved first",
                                    "B2",
                                    "C1",
                                    "C2",
                                    "No level")));
        }
    }

    @Test
    void onRequestTheMaterialsGoFromTheHighestLevelDownAndThoseWithoutALevelStillLast() throws Exception {
        Cookie anna = users.learner("anna");
        writeTheMaterialsOfEveryLevelOutOfOrder(users.idOf("anna"));

        list(anna, "?sort=level,desc")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name")
                        .value(contains(
                                "C2",
                                "C1",
                                "B2",
                                "B1 newest",
                                "B1 saved last",
                                "B1 saved first",
                                "A2",
                                "A1",
                                "No level")));
    }

    // Five of them: with two, a list in no order at all would be right every other time.
    @Test
    void materialsOfOneLevelUploadedAtTheSameMomentGoFromTheOneSavedLast() throws Exception {
        Cookie anna = users.learner("anna");
        for (String name : List.of("First", "Second", "Third", "Fourth", "Fifth")) {
            data.material(users.idOf("anna"), name, "B1", "parsed", UPLOADED);
        }

        for (String sort : List.of("", "?sort=level,desc")) {
            list(anna, sort)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].name")
                            .value(contains("Fifth", "Fourth", "Third", "Second", "First")));
        }
    }

    @Test
    void onlyTheOwnMaterialsThatAreNotArchivedAreListedAndCounted() throws Exception {
        Cookie anna = users.learner("anna");
        Long owner = users.idOf("anna");
        users.learner("boris");
        data.material(owner, "Mine", "B1", "parsed", UPLOADED);
        data.archive(data.material(owner, "Mine, archived", "B1", "parsed", UPLOADED));
        data.material(users.idOf("boris"), "Of Boris", "B1", "parsed", UPLOADED);

        list(anna, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name").value(contains("Mine")))
                .andExpect(jsonPath("$.page.totalElements").value(1));
        // A full page: the number of all materials is then the one the database has counted.
        list(anna, "?size=1").andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "''                         | For students, For students too, For myself | 3",
                "?audience=students         | For students, For students too             | 2",
                "?audience=self             | For myself                                 | 1",
                // A full page: the number of all materials is then the one the database has counted.
                "?size=1                    | For students                               | 3",
                "?size=1&audience=students  | For students                               | 2",
                "?size=1&audience=self      | For myself                                 | 1"
            })
    void theAudienceNamesWhoseMaterialsAreListedAndCounted(String query, String names, int total) throws Exception {
        Cookie anna = users.learner("anna");
        Long owner = users.idOf("anna");
        data.material(owner, "For students", "A1", "parsed", UPLOADED);
        data.material(owner, "For students too", "A2", "parsed", UPLOADED);
        data.placeInAnOwnCourse(data.material(owner, "For myself", "B1", "parsed", UPLOADED));

        list(anna, query)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name").value(contains(names.split(", "))))
                .andExpect(jsonPath("$.page.totalElements").value(total));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "?size=2                  | Unit 1, Unit 2 | 2 | 0 | 3",
                "?size=2&page=1           | Unit 3, Unit 4 | 2 | 1 | 3",
                "?size=2&page=2           | Unit 5         | 2 | 2 | 3",
                "?size=5                  | Unit 1, Unit 2, Unit 3, Unit 4, Unit 5 | 5 | 0 | 1",
                "?size=2&sort=level,desc  | Unit 5, Unit 4 | 2 | 0 | 3",
                "?size=2&audience=students&page=1 | Unit 3, Unit 4 | 2 | 1 | 3"
            })
    void theListComesPageByPageWithTheNumberOfAllMaterials(String query, String names, int size, int number, int pages)
            throws Exception {
        Cookie anna = users.learner("anna");
        writeFiveMaterials(users.idOf("anna"));

        list(anna, query)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name").value(contains(names.split(", "))))
                .andExpect(content().json("""
                                {"page": {"size": %d, "number": %d, "totalElements": 5, "totalPages": %d}}
                                """.formatted(size, number, pages)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?size=2&page=3", "?size=2&page=1000", "?size=100&page=2147483647", "?page=2147483647"})
    void aPageAfterTheLastOneIsEmptyAndNoFault(String query) throws Exception {
        Cookie anna = users.learner("anna");
        writeFiveMaterials(users.idOf("anna"));

        list(anna, query)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(5));
    }

    // The number and the size of a page are read by the rules of Spring Data: what a wrong one becomes is kept here.
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "?size=101          | 100 | 0",
                "?size=2147483647   | 100 | 0",
                "?size=0            | 20  | 0",
                "?size=-5           | 20  | 0",
                "?size=many         | 20  | 0",
                "?size=             | 20  | 0",
                "?size=99999999999  | 20  | 0",
                "?size=2147483648   | 20  | 0",
                "?size=100          | 100 | 0",
                "?size=1            | 1   | 0",
                "?page=2147483648&size=2 | 2 | 0",
                "?page=-1           | 20  | 0",
                "?page=first        | 20  | 0",
                "?page=             | 20  | 0",
                "?page=1.5&size=2   | 2   | 0",
                "?size=2&size=3     | 2   | 0",
                "?page=1&page=2&size=2 | 2 | 1"
            })
    void aSizeOverTheLimitIsCutAWrongNumberOrSizeIsTheUsualOneAndOfTwoTheFirstIsRead(String query, int size, int number)
            throws Exception {
        Cookie anna = users.learner("anna");
        writeFiveMaterials(users.idOf("anna"));

        list(anna, query)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(size))
                .andExpect(jsonPath("$.page.number").value(number))
                .andExpect(jsonPath("$.page.totalElements").value(5));
    }

    // The values go as values, with their real characters: in the text of an address MockMvc would encode them again.
    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                " ",
                "name",
                "name,asc",
                "uploadedAt,desc",
                "Level",
                "LEVEL,asc",
                "level,up",
                "level,down",
                "level,descending",
                "level,",
                "level,asc,",
                "level,asc,name",
                "level, asc",
                " level",
                "level ",
                "level;asc",
                "level",
                "level,ASC",
                "level,Desc",
                "%",
                "%25",
                "%ZZ",
                "level%",
                "level,asc%",
                "level%2Casc",
                "Level%Quillfeather",
                "level\t",
                "level\n",
                "level\u0000",
                "level\u200B",
                "level\uFEFF",
                "level,de\u017Fc"
            })
    void anOrderThatIsNotByTheLevelIsRefusedWithItsField(String value) throws Exception {
        Cookie anna = users.learner("anna");
        writeFiveMaterials(users.idOf("anna"));

        mockMvc.perform(get(MATERIALS).queryParam("sort", value).cookie(anna))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                                {"code": "common.bad-request", "errors": [{"field": "sort", "code": "unknown"}]}
                                """));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "level,asc | level,asc",
                "level,asc | level,desc",
                "level,asc | name",
                "name | level,asc",
                "level,asc | %",
                "% | level,asc"
            })
    void anOrderGivenTwiceIsRefusedWithItsField(String first, String second) throws Exception {
        mockMvc.perform(get(MATERIALS).queryParam("sort", first, second).cookie(users.learner("anna")))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                                {"code": "common.bad-request", "errors": [{"field": "sort", "code": "unknown"}]}
                                """));
    }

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
        writeFiveMaterials(users.idOf("anna"));

        mockMvc.perform(get(MATERIALS).queryParam("audience", value).cookie(anna))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                                {"code": "common.bad-request", "errors": [{"field": "audience", "code": "unknown"}]}
                                """));
    }

    @ParameterizedTest
    @CsvSource({"self, self", "students, self", "self, friends"})
    void anAudienceGivenTwiceIsRefusedWithItsField(String first, String second) throws Exception {
        mockMvc.perform(get(MATERIALS).queryParam("audience", first, second).cookie(users.learner("anna")))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                                {"code": "common.bad-request", "errors": [{"field": "audience", "code": "unknown"}]}
                                """));
    }

    @Test
    void aWrongOrderAndAWrongAudienceAreNamedInOneAnswer() throws Exception {
        list(users.learner("anna"), "?sort=name&audience=friends&size=many")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[*].field").value(contains("audience", "sort")))
                .andExpect(jsonPath("$.errors[*].code").value(contains("unknown", "unknown")));
    }

    // A percent sign that begins no encoded character is a character of the value like any other.
    @Test
    void anOrderWithAPercentSignAndAWrongAudienceAreNamedInOneAnswer() throws Exception {
        mockMvc.perform(get(MATERIALS)
                        .queryParam("sort", "Level%Quillfeather")
                        .queryParam("audience", "x")
                        .cookie(users.learner("anna")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[*].field").value(contains("audience", "sort")))
                .andExpect(jsonPath("$.errors[*].code").value(contains("unknown", "unknown")));
    }

    @ParameterizedTest
    @CsvSource({
        "size, '\u0000'",
        "size, '2\u0000'",
        "page, '\u0000'",
        "page, '1\n'",
        "size, '\u200B5'",
        "size, %",
        "page, %",
        "size, 5%",
        "page, %31"
    })
    void aNumberOrASizeWithACharacterThatIsNoDigitIsReadAsTheUsualOne(String name, String value) throws Exception {
        Cookie anna = users.learner("anna");
        writeFiveMaterials(users.idOf("anna"));

        mockMvc.perform(get(MATERIALS).queryParam(name, value).cookie(anna))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.content.length()").value(5));
    }

    @Test
    void aParameterTheListDoesNotKnowChangesNothing() throws Exception {
        Cookie anna = users.learner("anna");
        writeFiveMaterials(users.idOf("anna"));

        list(anna, "?level=B1&name=Unit&order=desc")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(5));
    }

    @Test
    void aPageTakesOneQueryForTheRowsAndOneForTheirNumberHoweverManyMaterialsThereAre() throws Exception {
        users.learner("anna");
        Long owner = users.idOf("anna");
        materialWithExercises(owner, 0);

        assertThat(queriesOf(() -> page(owner, 20))).isEqualTo(2);

        for (int number = 1; number < 20; number++) {
            materialWithExercises(owner, number);
        }

        assertThat(queriesOf(() -> page(owner, 20))).isEqualTo(2);
        assertThat(queriesOf(() -> page(owner, 3))).isEqualTo(2);
    }

    @Test
    void thePageIsReadFromOneSnapshotWhenAMaterialIsSavedBetweenItsReads() throws Exception {
        Cookie anna = users.learner("anna");
        Long owner = users.idOf("anna");
        data.material(owner, "Unit 1", "A1", "parsed", UPLOADED);
        String before = body(list(anna, "").andExpect(status().isOk()));

        String during;
        // The owner locks the runs: the request has counted the materials and stops where it reads their rows.
        try (Connection connection = asOwner().getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            JdbcTemplate owning = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            owning.execute("LOCK TABLE core.parsing_run IN ACCESS EXCLUSIVE MODE");
            Future<ResultActions> answer = locks.meanwhile(() -> list(anna, ""));
            locks.waitUntilWaiting(1);
            new LibraryData(owning).material(owner, "Unit 2", "A2", "parsed", UPLOADED);
            connection.commit();
            during = body(
                    answer.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS).andExpect(status().isOk()));
        }

        assertThat(during).isEqualTo(before);
        list(anna, "")
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    private ResultActions list(Cookie session, String query) throws Exception {
        return mockMvc.perform(get(MATERIALS + query).cookie(session));
    }

    private static String body(ResultActions answer) throws Exception {
        String json = answer.andReturn().getResponse().getContentAsString();
        return JsonPath.parse(json).jsonString();
    }

    // A row of the list without exercises; the level, the state and the outcome are written as JSON, null or "word".
    private static String row(
            String code, String name, String level, String status, String state, String outcome, boolean canDelete) {
        return """
                {"id": "%s", "name": "%s", "level": %s, "status": "%s", "state": %s, "outcome": %s,
                 "exerciseCount": 0, "pendingFlagCount": 0, "approvedExerciseCount": 0, "canDelete": %s}
                """.formatted(code, name, level, status, state, outcome, canDelete);
    }

    // The whole answer with the rows of the levels in their order and the row without a level after them.
    private static String answer(List<String> rows, String last) {
        return """
                {"content": [%s, %s],
                 "page": {"size": 20, "number": 0, "totalElements": %d, "totalPages": 1}}
                """.formatted(String.join(", ", rows), last, rows.size() + 1);
    }

    // Six rows with nulls everywhere but one place: a field that only one row of the page has.
    private static Matcher<Iterable<? extends String>> onlyAt(int place, String value) {
        List<Matcher<? super String>> rows = new ArrayList<>(Collections.nCopies(6, nullValue(String.class)));
        rows.set(place, is(value));
        return contains(rows);
    }

    // Written against every order: neither the order of saving nor the time of the upload is the order by the level.
    private void writeTheMaterialsOfEveryLevelOutOfOrder(Long owner) {
        data.material(owner, "No level", null, "parsed", UPLOADED.plusSeconds(900));
        data.material(owner, "C1", "C1", "parsed", UPLOADED.plusSeconds(100));
        data.material(owner, "B1 saved first", "B1", "parsed", UPLOADED);
        data.material(owner, "A2", "A2", "parsed", UPLOADED.plusSeconds(800));
        data.material(owner, "B1 newest", "B1", "parsed", UPLOADED.plusSeconds(50));
        data.material(owner, "C2", "C2", "parsed", UPLOADED.plusSeconds(300));
        data.material(owner, "B1 saved last", "B1", "parsed", UPLOADED);
        data.material(owner, "A1", "A1", "parsed", UPLOADED.plusSeconds(10));
        data.material(owner, "B2", "B2", "parsed", UPLOADED.plusSeconds(700));
    }

    private void writeFiveMaterials(Long owner) {
        String[] levels = {"C1", "A1", "B2", "A2", "B1"};
        String[] names = {"Unit 5", "Unit 1", "Unit 4", "Unit 2", "Unit 3"};
        for (int number = 0; number < names.length; number++) {
            data.material(owner, names[number], levels[number], "parsed", UPLOADED);
        }
    }

    // Different levels, statuses, runs, exercises and flags: a query for each row or each run would be seen.
    private void materialWithExercises(Long owner, int number) {
        String status = number % 4 == 0 ? "processing" : "parsed";
        long material = data.material(owner, "Unit " + number, LEVELS[number % LEVELS.length], status, UPLOADED);
        for (int run = 0; run <= number % 3; run++) {
            long written = data.run(material, UPLOADED.plusSeconds(60L * (run + 1)), "completed");
            for (int exercise = 0; exercise <= number % 4; exercise++) {
                long saved = data.exercise(written, exercise % 2 == 0 ? "draft" : "approved");
                data.flagOnExercise(saved, "pending");
                data.flagOnTask(data.task(saved), "pending");
            }
        }
    }

    private int page(Long owner, int size) {
        return library.ownMaterials(owner, new LibraryQuery(null, null), PageRequest.of(0, size))
                .getContent()
                .size();
    }

    private long queriesOf(IntSupplier reading) {
        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean before = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            assertThat(reading.getAsInt()).isPositive();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(before);
        }
    }
}
