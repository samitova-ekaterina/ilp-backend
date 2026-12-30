package io.github.samitovaekaterina.ilp.materials.web;

import static io.github.samitovaekaterina.ilp.materials.TestLibrary.CODE;
import static io.github.samitovaekaterina.ilp.materials.TestLibrary.PAUSE;
import static io.github.samitovaekaterina.ilp.materials.TestLibrary.UPLOADED;
import static io.github.samitovaekaterina.ilp.materials.TestLibrary.row;
import static io.github.samitovaekaterina.ilp.materials.TestMaterials.NOW;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.materials.TestLibrary;
import io.github.samitovaekaterina.ilp.materials.TestMaterials;
import io.github.samitovaekaterina.ilp.materials.model.ParsingOutcome;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import io.github.samitovaekaterina.ilp.materials.service.UploadSettings;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.Authentication;
import org.springframework.util.unit.DataSize;

class MaterialControllerTest {

    private static final Authentication ANNA =
            new SignedInUser(5L, "anna@example.com", Set.of(Role.LEARNER)).toAuthentication();

    @TempDir
    private Path folder;

    private TestMaterials materials;

    private final TestLibrary library = new TestLibrary();

    private MaterialController controller;

    @BeforeEach
    void prepareTheUploadAndTheLibrary() {
        materials = new TestMaterials(folder);
        controller = new MaterialController(materials.materialUpload(), library.library());
    }

    @Test
    void anUploadedFileIsAnsweredWithTheAddressOfTheMaterial() throws IOException {
        byte[] lesson = Files.readAllBytes(pdf(folder, text("Lesson")));

        ResponseEntity<MaterialResponse> answer = controller.upload(form(lesson, "true"), ANNA);

        String id = materials.savedMaterials.getFirst().getPublicCode();
        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(answer.getHeaders().getLocation()).isEqualTo(URI.create("/api/v1/materials/" + id));
        assertThat(answer.getBody())
                .isEqualTo(new MaterialResponse(
                        id, "Unit 5", "A1", "ru", "self", "processing", "queued", null, lesson.length, 1, NOW));
        assertThat(materials.savedMaterials.getFirst().getOwnerUserId()).isEqualTo(5L);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "false", "yes", "1"})
    void onlyTheWordTrueConfirmsTheRights(String word) throws IOException {
        MaterialUploadRequest form = form(Files.readAllBytes(pdf(folder, text("Lesson"))), word);

        InvalidInputException refusal =
                catchThrowableOfType(InvalidInputException.class, () -> controller.upload(form, ANNA));

        assertThat(refusal.getViolations()).containsExactly(new Violation("rightsConfirmed", "assert-true"));
    }

    @Test
    void aFormWithoutAFileIsAnsweredAsAFaultOfTheForm() {
        MaterialUploadRequest form = new MaterialUploadRequest(null, "B1", "en", null, "true");

        InvalidInputException refusal =
                catchThrowableOfType(InvalidInputException.class, () -> controller.upload(form, ANNA));

        assertThat(refusal.getViolations()).containsExactly(new Violation("file", "missing"));
    }

    @Test
    void everyReasonNamedAfterAMaterialIsAmongTheRefusalsOfTheUploadExceptTheOneOfAMissingMaterial()
            throws NoSuchMethodException {
        Refuses named = MaterialController.class
                .getMethod("upload", MaterialUploadRequest.class, Authentication.class)
                .getAnnotation(Refuses.class);

        // An upload creates a material, so it cannot miss one; every other reason is about the file of an upload.
        assertThat(named.value())
                .contains(ErrorCode.BAD_REQUEST, ErrorCode.UNSUPPORTED_MEDIA_TYPE)
                .doesNotContain(ErrorCode.MATERIAL_NOT_FOUND)
                .containsAll(Arrays.stream(ErrorCode.values())
                        .filter(reason -> reason.getCode().startsWith("material."))
                        .filter(reason -> reason != ErrorCode.MATERIAL_NOT_FOUND)
                        .toList());
    }

    @Test
    void theReadingOfAMaterialNamesTheRefusalOfAMissingOneAndNoOther() throws NoSuchMethodException {
        Refuses named = MaterialController.class
                .getMethod("ownMaterial", String.class, Authentication.class)
                .getAnnotation(Refuses.class);

        assertThat(named.value()).containsExactly(ErrorCode.MATERIAL_NOT_FOUND);
    }

    @Test
    void aMaterialThatIsProcessedIsAnsweredWithThePauseOfTheSettings() {
        library.rows.put(CODE, row(ProcessingStatus.PROCESSING, true, null, null));

        ResponseEntity<MaterialResponse> answer = controller.ownMaterial(CODE, ANNA);

        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(answer.getHeaders().get(HttpHeaders.RETRY_AFTER)).containsExactly(String.valueOf(PAUSE));
        assertThat(answer.getBody())
                .isEqualTo(new MaterialResponse(
                        CODE, "Unit 5", "B1", "en", "students", "processing", "parsing", null, 2048, 7, UPLOADED));
    }

    @Test
    void aMaterialWhoseProcessingHasEndedIsAnsweredWithoutAPause() {
        library.rows.put(CODE, row(ProcessingStatus.NOT_PARSED, false, ParsingOutcome.TIMED_OUT, 31L));

        ResponseEntity<MaterialResponse> answer = controller.ownMaterial(CODE, ANNA);

        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(answer.getHeaders().containsHeader(HttpHeaders.RETRY_AFTER)).isFalse();
        assertThat(answer.getBody())
                .isEqualTo(new MaterialResponse(
                        CODE, "Unit 5", "B1", "en", "self", "not_parsed", null, "timed_out", 2048, 7, UPLOADED));
    }

    @Test
    void theFormKeepsTheNameOfTheFileOutOfALog() {
        assertThat(form(new byte[1], "true")).hasToString("MaterialUploadRequest[...]");
    }

    @Test
    void theLimitsAreTheOnesOfTheSettings() {
        UploadLimitsController limits =
                new UploadLimitsController(new UploadSettings(DataSize.ofKilobytes(2), 7, "work"));

        assertThat(limits.uploadLimits()).isEqualTo(new UploadLimitsResponse(2048, 7));
    }

    private static MaterialUploadRequest form(byte[] content, String rightsConfirmed) {
        return new MaterialUploadRequest(
                new MockMultipartFile("file", "Unit 5.pdf", "application/pdf", content),
                "A1",
                "ru",
                null,
                rightsConfirmed);
    }
}
