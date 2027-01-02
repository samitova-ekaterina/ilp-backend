package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.materials.service.FlaggedPlaces;
import io.github.samitovaekaterina.ilp.materials.service.MaterialApproval;
import io.github.samitovaekaterina.ilp.materials.service.MaterialExercises;
import io.github.samitovaekaterina.ilp.materials.service.ParsingReports;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What the signed-in user checks and approves after the parsing of an own material. */
@RestController
@Tag(name = "Parsing check")
@RequestMapping(MaterialController.ADDRESS + "/{id}")
public class ParsingCheckController {

    static final String PENDING_FLAG_COUNT =
            "The pending flags of the last completed parsing run, except those of exercises that are excluded or "
                    + "have no type.";

    static final String READY_EXERCISE_COUNT =
            "The drafts of the last completed parsing run that have a type and no pending flag and are not excluded.";

    private final ParsingReports reports;

    private final FlaggedPlaces places;

    private final MaterialExercises exercises;

    private final MaterialApproval approval;

    public ParsingCheckController(
            ParsingReports reports, FlaggedPlaces places, MaterialExercises exercises, MaterialApproval approval) {
        this.reports = reports;
        this.places = places;
        this.exercises = exercises;
        this.approval = approval;
    }

    @GetMapping("/parsing-report")
    @ApiResponse(responseCode = "200", description = "The numbers of the report at this moment.")
    @Refuses({ErrorCode.MATERIAL_NOT_FOUND, ErrorCode.MATERIAL_NOT_PARSED})
    @Operation(
            summary = "Show the report of parsing",
            description = "Returns what parsing found in a material of the signed-in user and what is left to check. "
                    + "A material without exercises has zeros. The report exists only for a parsed material. Only "
                    + "the user's own materials that are not archived are found.")
    public ParsingReportResponse ownReport(
            @Parameter(description = MaterialController.MATERIAL) @PathVariable String id,
            Authentication authentication) {
        return ParsingReportResponse.from(
                reports.ownReport(SignedInUser.from(authentication).id(), id));
    }

    @GetMapping("/flagged-places")
    @ApiResponse(responseCode = "200", description = "The flagged places of the material, without pages.")
    @Refuses({ErrorCode.MATERIAL_NOT_FOUND, ErrorCode.MATERIAL_NOT_PARSED})
    @Operation(
            summary = "List the flagged places",
            description =
                    "Returns the flagged places of a material of the signed-in user in the order of the document. "
                            + "Checked places stay in the list, except those a user flagged and the author corrected. "
                            + "Places of excluded exercises are left out. A place of an exercise without a type is not "
                            + "counted in pendingFlagCount.")
    public FlaggedPlacesResponse ownPlaces(
            @Parameter(description = MaterialController.MATERIAL) @PathVariable String id,
            Authentication authentication) {
        return FlaggedPlacesResponse.from(
                places.ownPlaces(SignedInUser.from(authentication).id(), id));
    }

    @GetMapping("/exercises")
    @ApiResponse(responseCode = "200", description = "All exercises of the material, without pages.")
    @Refuses({ErrorCode.MATERIAL_NOT_FOUND, ErrorCode.MATERIAL_NOT_PARSED})
    @Operation(
            summary = "List the exercises of a material",
            description = "Returns the exercises of a material of the signed-in user in the order of the document. "
                    + "Excluded exercises are in the list too. The list is empty when parsing found none.")
    public List<MaterialExerciseResponse> ownExercises(
            @Parameter(description = MaterialController.MATERIAL) @PathVariable String id,
            Authentication authentication) {
        return exercises.ownExercises(SignedInUser.from(authentication).id(), id).stream()
                .map(MaterialExerciseResponse::from)
                .toList();
    }

    @PostMapping(path = "/approval", produces = MediaType.APPLICATION_JSON_VALUE)
    @ApiResponse(responseCode = "200", description = "The numbers of the material after the approval.")
    @Refuses({
        ErrorCode.BAD_REQUEST,
        ErrorCode.MATERIAL_NOT_FOUND,
        ErrorCode.MATERIAL_NOT_PARSED,
        ErrorCode.PLACES_NOT_CHECKED,
        ErrorCode.NOTHING_TO_APPROVE,
        ErrorCode.EXERCISE_BODY_INVALID
    })
    @Operation(
            summary = "Approve the exercises of a material",
            description = "Approves every ready exercise in one operation, or none. The mode all is refused while a "
                    + "flagged place is not checked. The mode ready leaves the exercises with such places as drafts. "
                    + "Excluded exercises and those without a type are never approved.")
    public ApprovalResponse approve(
            @Parameter(description = MaterialController.MATERIAL) @PathVariable String id,
            @RequestBody ApprovalRequest body,
            Authentication authentication) {
        return ApprovalResponse.from(
                approval.approve(SignedInUser.from(authentication).id(), id, body.mode()));
    }
}
