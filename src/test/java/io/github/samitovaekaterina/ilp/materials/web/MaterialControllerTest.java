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
import io.github.samitovaekaterina.ilp.common.web.PageRequests;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.materials.TestLibrary;
import io.github.samitovaekaterina.ilp.materials.TestMaterials;
import io.github.samitovaekaterina.ilp.materials.model.LevelCount;
import io.github.samitovaekaterina.ilp.materials.model.MaterialRow;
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
import org.springframework.boot.data.autoconfigure.web.DataWebProperties;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.Authentication;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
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
        DataWebProperties settings = new DataWebProperties();
        settings.getPageable().setMaxPageSize(100);
        controller = new MaterialController(materials.materialUpload(), library.library(), new PageRequests(settings));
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
    void everyReasonNamedAfterAMaterialIsAmongTheRefusalsOfTheUploadExceptThoseAboutASavedOne()
            throws NoSuchMethodException {
        Refuses named = MaterialController.class
                .getMethod("upload", MaterialUploadRequest.class, Authentication.class)
                .getAnnotation(Refuses.class);

        // An upload creates a material: it neither misses one nor needs its parsing. The others are about the file.
        Set<ErrorCode> aboutASavedOne = Set.of(
                ErrorCode.MATERIAL_NOT_FOUND,
                ErrorCode.MATERIAL_NOT_PARSED,
                ErrorCode.PLACES_NOT_CHECKED,
                ErrorCode.NOTHING_TO_APPROVE);
        assertThat(named.value())
                .contains(ErrorCode.BAD_REQUEST, ErrorCode.UNSUPPORTED_MEDIA_TYPE)
                .doesNotContainAnyElementsOf(aboutASavedOne)
                .containsAll(Arrays.stream(ErrorCode.values())
                        .filter(reason -> reason.getCode().startsWith("material."))
                        .filter(reason -> !aboutASavedOne.contains(reason))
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
    void theListOfMaterialsNamesTheRefusalOfAWrongParameterAndNoOther() throws NoSuchMethodException {
        Refuses named = MaterialController.class
                .getMethod("ownMaterials", MultiValueMap.class, Authentication.class)
                .getAnnotation(Refuses.class);

        assertThat(named.value()).containsExactly(ErrorCode.BAD_REQUEST);
    }

    @Test
    void aPageOfMaterialsIsAnsweredWithItsRowsAndTheNumbersOfThePage() {
        library.before = 40;
        library.page.add(new MaterialRow(
                CODE,
                "Unit 5",
                "B1",
                "en",
                null,
                ProcessingStatus.PARSED,
                false,
                ParsingOutcome.COMPLETED,
                2048,
                7,
                UPLOADED,
                6,
                2,
                4,
                false));

        MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        parameters.add("page", "2");

        PagedModel<MaterialSummaryResponse> answer = controller.ownMaterials(parameters, ANNA);

        assertThat(answer.getContent())
                .containsExactly(
                        new MaterialSummaryResponse(CODE, "Unit 5", "B1", "parsed", null, null, 6, 2, 4, false));
        assertThat(answer.getMetadata()).isEqualTo(new PagedModel.PageMetadata(20, 2, 41, 3));
        assertThat(library.questions)
                .containsExactly(
                        "number in a course outside a course",
                        "rows in a course outside a course up, page 2 of 20, sorted false");
    }

    @Test
    void theAudienceAndTheOrderOfARequestAreTakenAsTheyWereTyped() {
        library.page.add(row(ProcessingStatus.PARSED, false, null, null));
        MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        parameters.add("audience", "self");
        parameters.add("sort", "level,desc");
        parameters.add("size", "5");

        controller.ownMaterials(parameters, ANNA);

        assertThat(library.questions)
                .containsExactly("number in a course", "rows in a course down, page 0 of 5, sorted false");
    }

    @Test
    void everyValueOfARepeatedParameterReachesTheLibrary() {
        MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        parameters.add("sort", "level,asc");
        parameters.add("sort", "level,desc");

        InvalidInputException refusal =
                catchThrowableOfType(InvalidInputException.class, () -> controller.ownMaterials(parameters, ANNA));

        assertThat(refusal.getViolations()).containsExactly(new Violation("sort", "unknown"));
    }

    @Test
    void theNumbersByTheLevelAreAnsweredInTheOrderOfTheLibrary() throws NoSuchMethodException {
        library.levels.add(new LevelCount("A1", 2));
        library.levels.add(new LevelCount(null, 1));
        MaterialLevelCountController counts = new MaterialLevelCountController(library.library());
        MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        parameters.add("audience", "students");

        assertThat(counts.ownMaterialsByLevel(parameters, ANNA))
                .containsExactly(new MaterialLevelCountResponse("A1", 2), new MaterialLevelCountResponse(null, 1));
        assertThat(library.questions).containsExactly("levels outside a course");
        assertThat(MaterialLevelCountController.class
                        .getMethod("ownMaterialsByLevel", MultiValueMap.class, Authentication.class)
                        .getAnnotation(Refuses.class)
                        .value())
                .containsExactly(ErrorCode.BAD_REQUEST);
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
