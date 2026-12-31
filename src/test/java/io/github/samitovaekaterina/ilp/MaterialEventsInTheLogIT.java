package io.github.samitovaekaterina.ilp;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.changedPdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.nothing;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pagesWithText;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.protection;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.materials.StoredTestFiles;
import io.github.samitovaekaterina.ilp.storage.StorageSettings;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.util.StringUtils;

// A file over the limit is refused by a started server only: UploadThroughTheServerIT looks at that line.
@ExtendWith(OutputCaptureExtension.class)
class MaterialEventsInTheLogIT extends IntegrationTestBase {

    private static final String MATERIALS = "/api/v1/materials";

    private static final String FILE_NAME = "Lanterns over the harbour";

    private static final String WORD_OF_THE_FILE = "Moonquartz";

    private static final String LEVEL_COUNTS = "/api/v1/material-level-counts";

    private static final List<String> PARTS = List.of("/parsing-report", "/flagged-places", "/exercises");

    // Words that nothing else writes: values of parameters as a user could type them.
    private static final String TYPED_AUDIENCE = "Quillfeather";

    private static final String TYPED_ORDER = "Marrowdusk,desc";

    // A value that may be the code of a material and is the code of none.
    private static final String MISSING = "ZZZZZZZZZZ";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StorageSettings storage;

    @TempDir
    private Path folder;

    private TestUsers users;

    @BeforeEach
    void theUsersOfTheTestHaveTheirDomain() {
        users = new TestUsers(mockMvc, "material-events-in-the-log.test");
    }

    @AfterEach
    void removeTheUsersWithTheirMaterialsAndFiles() throws IOException {
        List<String> files = keysOfTheFiles();
        users.removeAll();
        stored().deleteByKeys(files);
    }

    @Test
    void anUploadEveryRefusalOfOneAndAReadingOfAMaterialOfAnotherUserAreEventsWithTheNumberOfTheUser(
            CapturedOutput output) throws Exception {
        makeEveryStep();

        String anna = ", user " + users.idOf("anna");
        assertThat(output)
                .containsOnlyOnce("material-upload: user " + users.idOf("anna"))
                .containsOnlyOnce("course-create: user " + users.idOf("anna"))
                .containsOnlyOnce("material-upload: user " + users.idOf("boris"))
                .containsOnlyOnce("material-upload refused: common.bad-request" + anna)
                .containsOnlyOnce("material-upload refused: common.unsupported-media-type" + anna)
                .containsOnlyOnce("material-upload refused: auth.forbidden" + anna)
                .containsOnlyOnce("material-upload refused: material.unreadable-file" + anna)
                .containsOnlyOnce("material-upload refused: material.password-protected" + anna)
                .containsOnlyOnce("material-upload refused: material.extraction-not-allowed" + anna)
                .containsOnlyOnce("material-upload refused: material.too-many-pages" + anna)
                .containsOnlyOnce("material-upload refused: material.no-text-layer" + anna);
        // The material and its three parts. The whole phrase: in JSON the name of an action alone stands twice in one
        // event.
        assertThat(StringUtils.countOccurrencesOf(output.getAll(), "material-access refused"))
                .isEqualTo(4);
        assertThat(StringUtils.countOccurrencesOf(output.getAll(), "material-access refused: auth.forbidden" + anna))
                .isEqualTo(4);
    }

    @Test
    void neitherTheNameOfAFileNorItsTextNorItsPlaceNorAShortValueGetsIntoTheLog(CapturedOutput output)
            throws Exception {
        makeEveryStep();

        List<String> values = codesOfTheMaterials();
        List<String> files = keysOfTheFiles();
        assertThat(values).hasSize(2);
        assertThat(files).hasSize(2);
        assertThat(output)
                .doesNotContain("material-events-in-the-log.test")
                .doesNotContain(FILE_NAME)
                .doesNotContain(WORD_OF_THE_FILE)
                .doesNotContain(MISSING)
                .doesNotContain(TYPED_AUDIENCE)
                .doesNotContain("Marrowdusk")
                .doesNotContainIgnoringCase(values.getFirst())
                .doesNotContainIgnoringCase(values.getLast())
                .doesNotContain(files.getFirst())
                .doesNotContain(files.getLast());
    }

    @Test
    void aVisitorWhoIsNotSignedInUploadsNothing(CapturedOutput output) throws Exception {
        mockMvc.perform(form(lesson(), "self").with(AntiForgery.token()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));

        assertThat(output).doesNotContain("material-upload");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/upload-limits", "/api/v1/study-languages", "/api/v1/cefr-levels"})
    void aVisitorWhoIsNotSignedInReadsNoListOfTheUpload(String address) throws Exception {
        mockMvc.perform(get(address))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }

    // Through the API, as the screen sends the requests: the log is checked as the running server writes it.
    private void makeEveryStep() throws Exception {
        Cookie anna = users.learner("anna");
        AccessPermission noExtraction = new AccessPermission();
        noExtraction.setCanExtractContent(false);

        upload(anna, lesson(), "self").andExpect(status().isCreated());
        upload(anna, lesson(), "friends").andExpect(status().isBadRequest());
        upload(anna, lesson(), "students").andExpect(status().isForbidden());
        users.send(post(MATERIALS), anna, Map.of("level", "B1")).andExpect(status().isUnsupportedMediaType());
        upload(anna, WORD_OF_THE_FILE.getBytes(StandardCharsets.UTF_8), "self")
                .andExpect(status().isUnsupportedMediaType());
        upload(
                        anna,
                        content(changedPdf(
                                folder, protection("secret", new AccessPermission()), text(WORD_OF_THE_FILE))),
                        "self")
                .andExpect(status().isBadRequest());
        upload(anna, content(changedPdf(folder, protection("", noExtraction), text(WORD_OF_THE_FILE))), "self")
                .andExpect(status().isBadRequest());
        upload(anna, content(pdf(folder, pagesWithText(31))), "self").andExpect(status().isBadRequest());
        upload(anna, content(pdf(folder, nothing())), "self").andExpect(status().isBadRequest());

        upload(users.learner("boris"), lesson(), "self").andExpect(status().isCreated());
        read(anna, codeOfTheMaterialOf("anna")).andExpect(status().isOk());
        read(anna, codeOfTheMaterialOf("boris")).andExpect(status().isNotFound());
        read(anna, MISSING).andExpect(status().isNotFound());
        // In small letters a code is no code: the value is refused before the database is asked.
        read(anna, codeOfTheMaterialOf("boris").toLowerCase(Locale.ROOT)).andExpect(status().isNotFound());
        for (String part : PARTS) {
            read(anna, codeOfTheMaterialOf("anna") + part).andExpect(status().isConflict());
            read(anna, codeOfTheMaterialOf("boris") + part).andExpect(status().isNotFound());
        }

        mockMvc.perform(get(MATERIALS).cookie(anna))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value(FILE_NAME));
        mockMvc.perform(get(LEVEL_COUNTS).cookie(anna)).andExpect(status().isOk());
        mockMvc.perform(get(MATERIALS)
                        .queryParam("audience", TYPED_AUDIENCE)
                        .queryParam("sort", TYPED_ORDER)
                        .cookie(anna))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(LEVEL_COUNTS).queryParam("audience", TYPED_AUDIENCE).cookie(anna))
                .andExpect(status().isBadRequest());
        // A percent sign before a typed word: nothing reads the value as an encoded one and writes about it.
        mockMvc.perform(get(MATERIALS)
                        .queryParam("sort", "Level%" + TYPED_AUDIENCE)
                        .cookie(anna))
                .andExpect(status().isBadRequest());
    }

    private ResultActions read(Cookie session, String code) throws Exception {
        return mockMvc.perform(get(MATERIALS + "/" + code).cookie(session));
    }

    private String codeOfTheMaterialOf(String name) {
        return asOwner()
                .queryForObject(
                        "SELECT public_code FROM core.material WHERE owner_user_id = ?",
                        String.class,
                        users.idOf(name));
    }

    private List<String> codesOfTheMaterials() {
        return asOwner()
                .queryForList(
                        "SELECT m.public_code FROM core.material m JOIN core.app_user u ON u.id = m.owner_user_id"
                                + " WHERE u.email LIKE '%@material-events-in-the-log.test'",
                        String.class);
    }

    private ResultActions upload(Cookie session, byte[] content, String audience) throws Exception {
        return mockMvc.perform(form(content, audience).cookie(session).with(AntiForgery.token()));
    }

    private static MockMultipartHttpServletRequestBuilder form(byte[] content, String audience) {
        MockMultipartHttpServletRequestBuilder form =
                multipart(MATERIALS).file(new MockMultipartFile("file", FILE_NAME + ".pdf", null, content));
        form.param("level", "B1")
                .param("studyLanguage", "en")
                .param("audience", audience)
                .param("rightsConfirmed", "true");
        return form;
    }

    private byte[] lesson() throws IOException {
        return content(pdf(folder, text(WORD_OF_THE_FILE)));
    }

    private static byte[] content(Path file) throws IOException {
        return Files.readAllBytes(file);
    }

    private List<String> keysOfTheFiles() {
        return asOwner()
                .queryForList(
                        "SELECT m.file_location FROM core.material m JOIN core.app_user u ON u.id = m.owner_user_id"
                                + " WHERE u.email LIKE '%@material-events-in-the-log.test'",
                        String.class);
    }

    private StoredTestFiles stored() {
        return new StoredTestFiles(storage.disk().folder());
    }
}
