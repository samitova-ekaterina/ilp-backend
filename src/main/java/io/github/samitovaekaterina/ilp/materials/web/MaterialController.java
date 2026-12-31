package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.PageRequests;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.materials.service.LibraryQuery;
import io.github.samitovaekaterina.ilp.materials.service.MaterialLibrary;
import io.github.samitovaekaterina.ilp.materials.service.MaterialUpload;
import io.github.samitovaekaterina.ilp.materials.service.NewMaterial;
import io.github.samitovaekaterina.ilp.materials.service.OwnMaterial;
import io.github.samitovaekaterina.ilp.materials.service.UploadedFile;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** The materials of the signed-in user. */
@RestController
@Tag(name = "Materials")
@RequestMapping(MaterialController.ADDRESS)
public class MaterialController {

    static final String ADDRESS = "/api/v1/materials";

    static final String MATERIAL = "The short value that stands for the material in addresses.";

    static final String AUDIENCE = "audience";

    static final String SORT = "sort";

    static final String AUDIENCE_OF_A_LIST =
            "Whom the materials are for, students or self, and without it the materials for both.";

    private final MaterialUpload materialUpload;

    private final MaterialLibrary library;

    private final PageRequests pages;

    public MaterialController(MaterialUpload materialUpload, MaterialLibrary library, PageRequests pages) {
        this.materialUpload = materialUpload;
        this.library = library;
        this.pages = pages;
    }

    // The type of the answer is named here, so a client that does not take it is refused before anything is saved.
    // The annotation below tells the API description the code of the answer; the answer itself is built at the end.
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(
            responseCode = "201",
            description = "The material is saved and waits for parsing.",
            headers =
                    @Header(
                            name = HttpHeaders.LOCATION,
                            description = "The address of the new material.",
                            required = true,
                            schema = @Schema(type = "string", format = "uri-reference")))
    @Refuses({
        ErrorCode.BAD_REQUEST,
        ErrorCode.PASSWORD_PROTECTED,
        ErrorCode.EXTRACTION_NOT_ALLOWED,
        ErrorCode.TOO_MANY_PAGES,
        ErrorCode.NO_TEXT_LAYER,
        ErrorCode.FILE_TOO_LARGE,
        ErrorCode.UNSUPPORTED_MEDIA_TYPE,
        ErrorCode.UNREADABLE_FILE
    })
    @Operation(
            summary = "Upload a material",
            description = "Saves a PDF as a material of the signed-in user. Its name is the name of the file without "
                    + "the path and the ending .pdf, cut to 100 characters. The answer comes before the material is "
                    + "parsed. Only teachers may upload for students, only learners for themselves. The first own "
                    + "material in a language opens an own course.")
    public ResponseEntity<MaterialResponse> upload(
            @ModelAttribute MaterialUploadRequest form, Authentication authentication) {
        OwnMaterial material = materialUpload.upload(
                SignedInUser.from(authentication),
                new NewMaterial(
                        uploaded(form.file()),
                        form.level(),
                        form.studyLanguage(),
                        form.audience(),
                        Boolean.parseBoolean(form.rightsConfirmed())));
        return ResponseEntity.created(URI.create(ADDRESS + "/" + material.id())).body(MaterialResponse.from(material));
    }

    @GetMapping("/{id}")
    @ApiResponse(
            responseCode = "200",
            description = "The material with the state of its parsing.",
            headers =
                    @Header(
                            name = HttpHeaders.RETRY_AFTER,
                            description = "The number of seconds to wait before the next reading, sent only while "
                                    + "the material is processed.",
                            schema = @Schema(type = "integer")))
    @Refuses({ErrorCode.MATERIAL_NOT_FOUND})
    @Operation(
            summary = "Show a material",
            description = "Returns a material of the signed-in user with the state of its parsing. While the material "
                    + "is processed, the answer tells after how many seconds to ask again. Only the user's own "
                    + "materials that are not archived are found.")
    public ResponseEntity<MaterialResponse> ownMaterial(
            @Parameter(description = MATERIAL) @PathVariable String id, Authentication authentication) {
        OwnMaterial material =
                library.ownMaterial(SignedInUser.from(authentication).id(), id);
        ResponseEntity.BodyBuilder answer = ResponseEntity.ok();
        library.secondsUntilTheNextReading(material)
                .ifPresent(seconds -> answer.header(HttpHeaders.RETRY_AFTER, String.valueOf(seconds)));
        return answer.body(MaterialResponse.from(material));
    }

    @GetMapping
    @ApiResponse(responseCode = "200", description = "A page of the materials and the number of all of them.")
    @Refuses({ErrorCode.BAD_REQUEST})
    @Operation(
            summary = "List the materials",
            description = "Returns the materials of the signed-in user page by page, by the level. Inside a level the "
                    + "material uploaded last comes first, and materials without a level come last. Archived "
                    + "materials are left out. A page after the last one is empty.")
    @Parameter(
            name = "page",
            in = ParameterIn.QUERY,
            description = "The page number from 0, where a value outside 0 to 2147483647 or no whole number "
                    + "counts as 0.",
            schema = @Schema(type = "integer", defaultValue = "0", minimum = "0", maximum = "2147483647"))
    @Parameter(
            name = "size",
            in = ParameterIn.QUERY,
            description = "Materials per page from 1 to 100, where 101 to 2147483647 counts as 100 and any other "
                    + "value as 20.",
            schema = @Schema(type = "integer", defaultValue = "20", minimum = "1", maximum = "100"))
    @Parameter(
            name = SORT,
            in = ParameterIn.QUERY,
            description = "The order by the level, from the lowest up or from the highest down.",
            schema =
                    @Schema(
                            type = "string",
                            defaultValue = "level,asc",
                            allowableValues = {"level,asc", "level,desc"}))
    @Parameter(
            name = AUDIENCE,
            in = ParameterIn.QUERY,
            description = AUDIENCE_OF_A_LIST,
            schema =
                    @Schema(
                            type = "string",
                            allowableValues = {"students", "self"}))
    public PagedModel<MaterialSummaryResponse> ownMaterials(
            @Parameter(hidden = true) @RequestParam MultiValueMap<String, String> parameters,
            Authentication authentication) {
        return new PagedModel<>(library.ownMaterials(
                        SignedInUser.from(authentication).id(),
                        new LibraryQuery(parameters.get(AUDIENCE), parameters.get(SORT)),
                        pages.from(parameters))
                .map(MaterialSummaryResponse::from));
    }

    private static UploadedFile uploaded(MultipartFile file) {
        return file == null ? null : new UploadedFile(file.getOriginalFilename(), file.getResource());
    }
}
