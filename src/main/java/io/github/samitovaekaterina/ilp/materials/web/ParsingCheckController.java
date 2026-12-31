package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.materials.service.ParsingReports;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What the signed-in user checks after the parsing of an own material. */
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

    public ParsingCheckController(ParsingReports reports) {
        this.reports = reports;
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
}
