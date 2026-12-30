package io.github.samitovaekaterina.ilp.materials.web;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.samitovaekaterina.ilp.AntiForgery;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.materials.LibraryData;
import io.github.samitovaekaterina.ilp.materials.StoredTestFiles;
import io.github.samitovaekaterina.ilp.materials.service.MaterialLibrary;
import io.github.samitovaekaterina.ilp.storage.StorageSettings;
import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.http.Cookie;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

class MaterialReadingIT extends IntegrationTestBase {

    private static final String MATERIALS = "/api/v1/materials";

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    // The pause that IntegrationTestBase names for every test with the application.
    private static final String PAUSE = "3";

    private static final String[] LEVELS = {"A1", "A2", "B1", "B2", "C1", "C2", null};

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MaterialLibrary library;

    @Autowired
    private StorageSettings storage;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @TempDir
    private Path folder;

    private final LibraryData data = new LibraryData(asOwner());

    private final List<String> storedFiles = new ArrayList<>();

    private TestUsers users;

    @BeforeEach
    void prepareTheUsers() {
        users = new TestUsers(mockMvc, "material-reading.test");
    }

    @AfterEach
    void removeTheUsersWithTheirMaterialsAndFiles() {
        users.removeAll();
        new StoredTestFiles(storage.disk().folder()).deleteByKeys(storedFiles);
    }

    @Test
    void aVisitorWhoIsNotSignedInIsAskedToSignIn() throws Exception {
        long material = data.material(idOfANewLearner("anna"), "Unit 5", "B1", "parsed", UPLOADED);

        mockMvc.perform(get(MATERIALS + "/" + data.codeOf(material)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }

    @Test
    void aMaterialInTheQueueIsReadWithEveryFieldAndThePauseBeforeTheNextReading() throws Exception {
        Cookie anna = users.learner("anna");
        long material = data.material(users.idOf("anna"), "Unit 5", "B1", "processing", UPLOADED);

        mockMvc.perform(get(MATERIALS + "/" + data.codeOf(material)).cookie(anna))
                .andExpect(status().isOk())
                .andExpect(header().string("Retry-After", PAUSE))
                .andExpect(content().json("""
                                {"id": "%s", "name": "Unit 5", "level": "B1", "studyLanguage": "en",
                                 "audience": "students", "status": "processing", "state": "queued", "outcome": null,
                                 "sizeBytes": 2048, "pageCount": 7, "uploadedAt": "2026-12-01T10:15:30Z"}
                                """.formatted(data.codeOf(material)), JsonCompareMode.STRICT));
    }

    @Test
    void aMaterialWhoseRunStillGoesIsBeingParsedWhateverItsEarlierRunsWere() throws Exception {
        Cookie anna = users.learner("anna");
        long material = data.material(users.idOf("anna"), "Unit 5", "B1", "processing", UPLOADED);
        data.run(material, UPLOADED.plusSeconds(60), "failed");
        data.run(material, UPLOADED.plusSeconds(120), null);

        mockMvc.perform(get(MATERIALS + "/" + data.codeOf(material)).cookie(anna))
                .andExpect(status().isOk())
                .andExpect(header().string("Retry-After", PAUSE))
                .andExpect(jsonPath("$.status").value("processing"))
                .andExpect(jsonPath("$.state").value("parsing"))
                .andExpect(jsonPath("$.outcome").value((Object) null));
    }

    @Test
    void aMaterialPutIntoTheQueueAgainIsInTheQueueThoughItsEarlierRunFailed() throws Exception {
        Cookie anna = users.learner("anna");
        long material = data.material(users.idOf("anna"), "Unit 5", "B1", "processing", UPLOADED);
        data.run(material, UPLOADED.plusSeconds(60), "failed");

        mockMvc.perform(get(MATERIALS + "/" + data.codeOf(material)).cookie(anna))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("queued"))
                .andExpect(jsonPath("$.outcome").value((Object) null));
    }

    @ParameterizedTest
    @CsvSource({"failed, timed_out", "timed_out, failed"})
    void aMaterialThatWasNotParsedTellsTheOutcomeOfTheRunBegunLast(String earlier, String later) throws Exception {
        Cookie anna = users.learner("anna");
        long material = data.material(users.idOf("anna"), "Unit 5", "B1", "not_parsed", UPLOADED);
        // Written in the other order: the last run is known by its beginning, not by the number of its row.
        data.run(material, UPLOADED.plusSeconds(120), later);
        data.run(material, UPLOADED.plusSeconds(60), earlier);

        mockMvc.perform(get(MATERIALS + "/" + data.codeOf(material)).cookie(anna))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Retry-After"))
                .andExpect(jsonPath("$.status").value("not_parsed"))
                .andExpect(jsonPath("$.state").value((Object) null))
                .andExpect(jsonPath("$.outcome").value(later));
    }

    @Test
    void ofTwoRunsBegunAtTheSameMomentTheOneWrittenLastIsTheLast() throws Exception {
        Cookie anna = users.learner("anna");
        long material = data.material(users.idOf("anna"), "Unit 5", "B1", "not_parsed", UPLOADED);
        data.run(material, UPLOADED.plusSeconds(60), "failed");
        data.run(material, UPLOADED.plusSeconds(60), "timed_out");

        mockMvc.perform(get(MATERIALS + "/" + data.codeOf(material)).cookie(anna))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("timed_out"));
    }

    @ParameterizedTest
    @CsvSource({"parsed, completed", "text_not_extracted, text_not_extracted"})
    void aMaterialWhoseProcessingEndedOtherwiseHasNeitherAStateNorAnOutcomeNorAPause(String status, String outcome)
            throws Exception {
        Cookie anna = users.learner("anna");
        long material = data.material(users.idOf("anna"), "Unit 5", "B1", status, UPLOADED);
        data.run(material, UPLOADED.plusSeconds(60), outcome);

        mockMvc.perform(get(MATERIALS + "/" + data.codeOf(material)).cookie(anna))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Retry-After"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.state").value((Object) null))
                .andExpect(jsonPath("$.outcome").value((Object) null));
    }

    @Test
    void aMaterialWithoutALevelIsReadWithoutOne() throws Exception {
        Cookie anna = users.learner("anna");
        long material = data.material(users.idOf("anna"), "Unit 5", null, "parsed", UPLOADED);

        mockMvc.perform(get(MATERIALS + "/" + data.codeOf(material)).cookie(anna))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Unit 5"))
                .andExpect(jsonPath("$.level").value((Object) null));
    }

    @Test
    void anUploadedMaterialIsReadAsTheUploadAnsweredIt() throws Exception {
        Cookie anna = users.learner("anna");
        byte[] lesson = Files.readAllBytes(pdf(folder, text("Lesson")));

        MvcResult upload = mockMvc.perform(multipart(MATERIALS)
                        .file(new MockMultipartFile("file", "Unit 5.pdf", null, lesson))
                        .param("level", "B1")
                        .param("studyLanguage", "en")
                        .param("rightsConfirmed", "true")
                        .cookie(anna)
                        .with(AntiForgery.token()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.audience").value("self"))
                .andExpect(jsonPath("$.state").value("queued"))
                .andExpect(jsonPath("$.outcome").value((Object) null))
                .andReturn();
        storedFiles.addAll(asOwner()
                .queryForList(
                        "SELECT file_location FROM core.material WHERE owner_user_id = ?",
                        String.class,
                        users.idOf("anna")));
        String answer = upload.getResponse().getContentAsString();

        mockMvc.perform(get(upload.getResponse().getHeader("Location")).cookie(anna))
                .andExpect(status().isOk())
                .andExpect(header().string("Retry-After", PAUSE))
                .andExpect(content().json(answer, JsonCompareMode.STRICT));
        assertThat(JsonPath.<String>read(answer, "$.id")).hasSize(10);
    }

    @Test
    void aMaterialOfAnotherUserAnArchivedOneAndAMissingOneAreAnsweredTheSameAndOnlyTheFirstIsLogged() throws Exception {
        Cookie anna = users.learner("anna");
        long ofBoris = data.material(idOfANewLearner("boris"), "Lanterns over the harbour", "B1", "parsed", UPLOADED);
        long archived = data.material(users.idOf("anna"), "Unit 5", "B1", "parsed", UPLOADED);
        data.archive(archived);
        long removed = data.material(users.idOf("anna"), "Unit 6", "B1", "parsed", UPLOADED);
        String missing = data.codeOf(removed);
        asOwner().update("DELETE FROM core.material WHERE id = ?", removed);

        try (CapturedLog log = CapturedLog.of(MaterialLibrary.class)) {
            List<Map<String, Object>> answers = new ArrayList<>();
            for (String code : List.of(data.codeOf(ofBoris), data.codeOf(archived), missing)) {
                String answer = mockMvc.perform(get(MATERIALS + "/" + code).cookie(anna))
                        .andExpect(status().isNotFound())
                        .andExpect(jsonPath("$.code").value("material.not-found"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
                Map<String, Object> fields = JsonPath.read(answer, "$");
                // The address and the number of the request are the only fields that may differ.
                fields.remove("instance");
                fields.remove("requestId");
                answers.add(fields);
            }

            assertThat(answers.get(0)).containsKeys("title", "status", "detail", "code");
            assertThat(answers.get(1)).isEqualTo(answers.get(0));
            assertThat(answers.get(2)).isEqualTo(answers.get(0));
            assertThat(log.lines())
                    .containsExactly("WARN material-access refused: auth.forbidden, user " + users.idOf("anna"));
            assertThat(log.everything())
                    .doesNotContain(data.codeOf(ofBoris))
                    .doesNotContain("Lanterns over the harbour");
        }
        // The owner still reads the material another user asked for.
        mockMvc.perform(get(MATERIALS + "/" + data.codeOf(ofBoris)).cookie(users.signIn("boris")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Lanterns over the harbour"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"lower", "short", "long", "space", "letter-o", "another-alphabet", "five-thousand"})
    void aValueThatIsNotACodeIsAnsweredAsAMissingMaterial(String kind) throws Exception {
        Cookie anna = users.learner("anna");
        String code = data.codeOf(data.material(users.idOf("anna"), "Unit 5", "B1", "parsed", UPLOADED));
        String value = switch (kind) {
            case "lower" -> code.toLowerCase();
            case "short" -> code.substring(1);
            case "long" -> code + "A";
            case "space" -> code.substring(1) + " ";
            case "letter-o" -> code.substring(1) + "O";
            case "another-alphabet" -> code.substring(1) + "\u0416";
            default -> code.repeat(500);
        };

        mockMvc.perform(get(MATERIALS + "/{id}", value).cookie(anna))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("material.not-found"));
    }

    @Test
    void aValueWithTheZeroCharacterIsRefusedBeforeItReachesTheApplication() throws Exception {
        Cookie anna = users.learner("anna");
        String code = data.codeOf(data.material(users.idOf("anna"), "Unit 5", "B1", "parsed", UPLOADED));

        // The firewall of Spring Security answers it, as at every address: the database is never asked.
        mockMvc.perform(get(MATERIALS + "/{id}", code.substring(1) + "\u0000").cookie(anna))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aMaterialIsReadByOneQueryHoweverManyMaterialsAndRunsTheUserHas() throws Exception {
        Long anna = idOfANewLearner("anna");
        String first = data.codeOf(materialWithRuns(anna, 0));

        assertThat(queriesOfTheReading(anna, first)).isEqualTo(1);

        String last = first;
        for (int number = 1; number < 20; number++) {
            last = data.codeOf(materialWithRuns(anna, number));
        }

        assertThat(queriesOfTheReading(anna, first)).isEqualTo(1);
        assertThat(queriesOfTheReading(anna, last)).isEqualTo(1);
    }

    // Different levels, statuses and numbers of runs: a query for each of them would be seen.
    private long materialWithRuns(Long ownerId, int number) {
        String status = number % 2 == 0 ? "not_parsed" : "processing";
        long material = data.material(ownerId, "Unit " + number, LEVELS[number % LEVELS.length], status, UPLOADED);
        for (int run = 0; run <= number % 3; run++) {
            data.run(material, UPLOADED.plusSeconds(60L * (run + 1)), run % 2 == 0 ? "failed" : "timed_out");
        }
        return material;
    }

    private long queriesOfTheReading(Long userId, String code) {
        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean before = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            assertThat(library.ownMaterial(userId, code).id()).isEqualTo(code);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(before);
        }
    }

    private Long idOfANewLearner(String name) throws Exception {
        users.learner(name);
        return users.idOf(name);
    }
}
