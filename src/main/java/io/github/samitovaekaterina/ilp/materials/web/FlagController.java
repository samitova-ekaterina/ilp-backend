package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.materials.service.PlaceConfirmation;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** What the signed-in user does with a flag of an own material. */
@RestController
@Tag(name = "Parsing check")
@RequestMapping("/api/v1/flags/{id}")
public class FlagController {

    private final PlaceConfirmation confirmation;

    public FlagController(PlaceConfirmation confirmation) {
        this.confirmation = confirmation;
    }

    @PostMapping("/confirmation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The flagged place is confirmed.")
    @Refuses({ErrorCode.FLAG_NOT_FOUND, ErrorCode.FLAG_CLOSED, ErrorCode.FLAG_NOT_CONFIRMABLE})
    @Operation(
            summary = "Confirm a flagged place",
            description = "Closes the flag and leaves the place as it is. Only a place that has the action confirm can "
                    + "be confirmed. Only flags of the last completed parsing run are found, in the user's own "
                    + "materials that are not archived.")
    public void confirm(
            @Parameter(description = "The id of the flag, as the list of flagged places gives it.") @PathVariable
                    String id,
            Authentication authentication) {
        confirmation.confirm(SignedInUser.from(authentication).id(), id);
    }
}
