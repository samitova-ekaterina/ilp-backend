package io.github.samitovaekaterina.ilp.materials.web;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.changedPdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.nothing;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pagesWithText;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.protection;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.AntiForgery;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.materials.StoredTestFiles;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import io.github.samitovaekaterina.ilp.materials.service.MaterialUploaded;
import io.github.samitovaekaterina.ilp.storage.StorageSettings;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Import(MaterialUploadIT.WhatIsToldAfterTheEnd.class)
class MaterialUploadIT extends IntegrationTestBase {

    private static final String MATERIALS = "/api/v1/materials";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StorageSettings storage;

    @MockitoSpyBean
    private MaterialRepository repository;

    @Autowired
    private WhatIsToldAfterTheEnd told;

    @TempDir
    private Path folder;

    private TestUsers users;

    private Cookie anna;

    private List<Path> filesBefore;

    @BeforeEach
    void aLearnerIsSignedIn() throws Exception {
        users = new TestUsers(mockMvc, "material-upload.test");
        anna = users.learner("anna");
        filesBefore = stored().all();
        told.materials.clear();
    }

    @AfterEach
    void removeTheUsersWithTheirMaterialsAndTheFiles() throws IOException {
        users.removeAll();
        stored().delete(newFiles());
    }

    @Test
    void aPdfIsStoredAndAnsweredAsAMaterialThatWaitsForParsing() throws Exception {
        byte[] lesson = Files.readAllBytes(pdf(folder, text("Lesson"), nothing()));

        ResultActions answer =
                upload(file("Глагол to be.pdf", lesson), "B1", "en", "true").andExpect(status().isCreated());

        JsonNode material = json(answer);
        String id = material.path("id").asText();
        assertThat(id).matches("[2-9A-HJKMNP-Z]{10}");
        assertThat(answer.andReturn().getResponse().getHeader("Location")).isEqualTo(MATERIALS + "/" + id);
        // Neither the number of the row, nor the key of the file, nor the moment of the confirmation is shown.
        assertThat(material.fieldNames())
                .toIterable()
                .containsExactlyInAnyOrder(
                        "id",
                        "name",
                        "level",
                        "studyLanguage",
                        "audience",
                        "status",
                        "state",
                        "outcome",
                        "sizeBytes",
                        "pageCount",
                        "uploadedAt");
        assertThat(material.path("name").asText()).isEqualTo("Глагол to be");
        assertThat(material.path("level").asText()).isEqualTo("B1");
        assertThat(material.path("studyLanguage").asText()).isEqualTo("en");
        assertThat(material.path("status").asText()).isEqualTo("processing");
        assertThat(material.path("state").asText()).isEqualTo("queued");
        assertThat(material.path("outcome").isNull()).isTrue();
        assertThat(material.path("sizeBytes").asInt()).isEqualTo(lesson.length);
        assertThat(material.path("pageCount").asInt()).isEqualTo(2);

        Map<String, Object> row = asOwner()
                .queryForMap(
                        "SELECT m.name, m.owner_user_id, m.file_location, m.file_size_bytes, m.page_count,"
                                + " m.has_text_layer, m.processing_status, m.course_id, l.name AS level, g.code,"
                                + " m.rights_confirmed_at = m.uploaded_at AS confirmed"
                                + " FROM core.material m JOIN core.cefr_level l ON l.id = m.cefr_level_id"
                                + " JOIN core.language g ON g.id = m.study_language_id WHERE m.public_code = ?",
                        id);
        assertThat(row)
                .containsEntry("name", "Глагол to be")
                .containsEntry("owner_user_id", users.idOf("anna"))
                .containsEntry("file_size_bytes", lesson.length)
                .containsEntry("page_count", 2)
                .containsEntry("has_text_layer", true)
                .containsEntry("processing_status", "processing")
                .containsEntry("level", "B1")
                .containsEntry("code", "en")
                .containsEntry("confirmed", true);
        Path stored = Path.of(storage.disk().folder()).resolve((String) row.get("file_location"));
        assertThat(Files.readAllBytes(stored)).isEqualTo(lesson);
        assertThat(newFiles()).containsExactly(stored);
        assertThat(Instant.parse(material.path("uploadedAt").asText())).isBeforeOrEqualTo(Instant.now());
    }

    @Test
    void everyFaultOfTheFormIsNamedInOneAnswer() throws Exception {
        send(multipart(MATERIALS))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("common.bad-request"))
                .andExpect(content().json("""
                        {"errors": [{"field": "file", "code": "missing"},
                                    {"field": "level", "code": "not-blank"},
                                    {"field": "studyLanguage", "code": "not-blank"},
                                    {"field": "rightsConfirmed", "code": "assert-true"}]}
                        """));

        assertNothingIsKept();
    }

    @Test
    void aCharacterTheDatabaseCannotHoldIsAnsweredAsAnUnknownWord() throws Exception {
        byte[] lesson = Files.readAllBytes(pdf(folder, text("Lesson")));

        upload(file("Unit\u0000 5.pdf", lesson), "B1\u0000", "e\u0000n", "true")
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"errors": [{"field": "level", "code": "unknown"},
                                    {"field": "studyLanguage", "code": "unknown"}]}
                        """));
        upload(file("Unit\u0000 5.pdf", lesson), "B1", "en", "true")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Unit 5"));
    }

    @Test
    void aLanguageOfTheScreenWithoutRecognitionWordsIsRefused() throws Exception {
        upload(file("Unit 5.pdf", Files.readAllBytes(pdf(folder, text("Lesson")))), "B1", "ru", "true")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("studyLanguage"))
                .andExpect(jsonPath("$.errors[0].code").value("unknown"));

        assertNothingIsKept();
    }

    @Test
    void everyFileThatCannotBecomeAMaterialIsRefusedByItsNameAndNothingIsKept() throws Exception {
        AccessPermission noExtraction = new AccessPermission();
        noExtraction.setCanExtractContent(false);
        byte[] lesson = Files.readAllBytes(pdf(folder, text("Lesson")));

        assertRefused("Just a text.".getBytes(StandardCharsets.UTF_8), 415, "material.unreadable-file");
        assertRefused(Arrays.copyOf(lesson, 40), 415, "material.unreadable-file");
        assertRefused(
                Files.readAllBytes(changedPdf(folder, protection("secret", new AccessPermission()), text("Lesson"))),
                400,
                "material.password-protected");
        assertRefused(
                Files.readAllBytes(changedPdf(folder, protection("", noExtraction), text("Lesson"))),
                400,
                "material.extraction-not-allowed");
        assertRefused(Files.readAllBytes(pdf(folder, pagesWithText(31))), 400, "material.too-many-pages");
        assertRefused(Files.readAllBytes(pdf(folder, nothing())), 400, "material.no-text-layer");
        assertNothingIsKept();
    }

    @Test
    void aFileOfThirtyPagesIsAccepted() throws Exception {
        upload(file("Unit 5.pdf", Files.readAllBytes(pdf(folder, pagesWithText(30)))), "B1", "en", "true")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pageCount").value(30));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "false", "true\0"})
    void onlyTheMissingConfirmationIsNamedWhenTheRestIsRight(String word) throws Exception {
        MockMultipartHttpServletRequestBuilder form =
                multipart(MATERIALS).file(file("Unit 5.pdf", Files.readAllBytes(pdf(folder, text("Lesson")))));
        form.param("level", "B1").param("studyLanguage", "en");
        if (!word.isEmpty()) {
            form.param("rightsConfirmed", word);
        }

        send(form)
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"errors": [{"field": "rightsConfirmed", "code": "assert-true"}]}
                        """))
                .andExpect(jsonPath("$.errors.length()").value(1));

        assertNothingIsKept();
    }

    @Test
    void whenTheRowIsNotSavedTheAnswerIsAFailureAndTheFileIsDeletedWithTheNewCourse() throws Exception {
        doThrow(new DataIntegrityViolationException("refused")).when(repository).save(any());

        upload(file("Unit 5.pdf", Files.readAllBytes(pdf(folder, text("Lesson")))), "B1", "en", "true")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("common.internal-error"));

        assertNothingIsKept();
        assertThat(told.materials).isEmpty();
    }

    @Test
    void theNumberOfAMaterialIsToldOnceAfterTheEndOfTheOperation() throws Exception {
        upload(file("Unit 5.pdf", Files.readAllBytes(pdf(folder, text("Lesson")))), "B1", "en", "true")
                .andExpect(status().isCreated());

        assertThat(told.materials)
                .containsExactly(asOwner()
                        .queryForObject(
                                "SELECT id FROM core.material WHERE owner_user_id = ?",
                                Long.class,
                                users.idOf("anna")));
    }

    /** Hears of a material the way the parsing will: only when the row is there for everyone. */
    static class WhatIsToldAfterTheEnd {

        private final List<Long> materials = new CopyOnWriteArrayList<>();

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        void hear(MaterialUploaded event) {
            materials.add(event.materialId());
        }
    }

    @Test
    void aClientThatDoesNotTakeTheAnswerIsRefusedBeforeAnythingIsKept() throws Exception {
        MockMultipartFile lesson = file("Unit 5.pdf", Files.readAllBytes(pdf(folder, text("Lesson"))));

        for (String types : List.of(
                "text/plain",
                "application/pdf",
                "application/json;q=0",
                "text/plain, application/json;q=0",
                "application/json;q=0, */*",
                "application/*;q=0",
                "*/*;q=0")) {
            upload(lesson, "B1", "en", "true", types)
                    .andExpect(status().isNotAcceptable())
                    .andExpect(header().doesNotExist("Location"))
                    .andExpect(jsonPath("$.code").value("common.bad-request"));
        }
        assertNothingIsKept();
        assertThat(told.materials).isEmpty();

        upload(lesson, "B1", "en", "true", "application/json").andExpect(status().isCreated());
        assertThat(newFiles()).hasSize(1);
        assertThat(told.materials).hasSize(1);
        upload(lesson, "B1", "en", "true", "application/*;q=0.1").andExpect(status().isCreated());
    }

    // JSON is sent in UTF-8 and nothing else: an answer that cannot be written would come after the work is done.
    @ParameterizedTest
    @ValueSource(
            strings = {
                "application/json;charset=ISO-8859-1",
                "application/json;charset=windows-1251",
                "application/json;charset=UTF-16",
                "application/json;charset=ISO-8859-1, application/json;charset=UTF-8",
                "application/json;charset=ISO-8859-1;q=0, application/json"
            })
    void anotherEncodingInTheRequestDoesNotStopTheAnswer(String types) throws Exception {
        MockMultipartFile lesson = file("Unit 5.pdf", Files.readAllBytes(pdf(folder, text("Lesson"))));

        upload(lesson, "B1", "en", "true", types)
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.name").value("Unit 5"));
        assertThat(told.materials).hasSize(1);
    }

    @Test
    void aBodyThatIsNotAFormWithAFileIsNotTaken() throws Exception {
        users.send(post(MATERIALS), anna, Map.of("level", "B1"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("common.unsupported-media-type"));
    }

    @Test
    void theLimitsAreTheOnesOfTheSettings() throws Exception {
        mockMvc.perform(get("/api/v1/upload-limits").cookie(anna))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"maxFileSizeBytes": 52428800, "maxPageCount": 30}
                        """));
    }

    private void assertRefused(byte[] content, int status, String name) throws Exception {
        upload(file("Unit 5.pdf", content), "B1", "en", "true")
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(name))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    private void assertNothingIsKept() throws IOException {
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT count(*) FROM core.material WHERE owner_user_id = ?",
                                Integer.class,
                                users.idOf("anna")))
                .isZero();
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT (SELECT count(*) FROM core.course WHERE owner_user_id = ?)"
                                        + " + (SELECT count(*) FROM core.learning_link WHERE learner_user_id = ?)",
                                Integer.class,
                                users.idOf("anna"),
                                users.idOf("anna")))
                .isZero();
        assertThat(newFiles()).isEmpty();
    }

    private ResultActions upload(MockMultipartFile file, String level, String studyLanguage, String rightsConfirmed)
            throws Exception {
        return upload(file, level, studyLanguage, rightsConfirmed, "*/*");
    }

    private ResultActions upload(
            MockMultipartFile file, String level, String studyLanguage, String rightsConfirmed, String accepted)
            throws Exception {
        MockMultipartHttpServletRequestBuilder form = multipart(MATERIALS).file(file);
        form.header("Accept", accepted);
        form.param("level", level).param("studyLanguage", studyLanguage).param("rightsConfirmed", rightsConfirmed);
        return send(form);
    }

    private ResultActions send(MockMultipartHttpServletRequestBuilder form) throws Exception {
        form.cookie(anna).with(AntiForgery.token());
        return mockMvc.perform(form);
    }

    private static MockMultipartFile file(String name, byte[] content) {
        // The type the browser names is not the type of the file on purpose: the server looks into the file.
        return new MockMultipartFile("file", name, "text/plain", content);
    }

    private static JsonNode json(ResultActions answer) throws Exception {
        return JSON.readTree(answer.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private List<Path> newFiles() throws IOException {
        return stored().all().stream()
                .filter(file -> !filesBefore.contains(file))
                .toList();
    }

    private StoredTestFiles stored() {
        return new StoredTestFiles(storage.disk().folder());
    }
}
