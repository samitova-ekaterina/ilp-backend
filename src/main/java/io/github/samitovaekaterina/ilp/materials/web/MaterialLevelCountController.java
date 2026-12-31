package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.materials.service.MaterialLibrary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The numbers of the materials of the signed-in user by the level. */
@RestController
@Tag(name = "Materials")
@RequestMapping("/api/v1/material-level-counts")
public class MaterialLevelCountController {

    private final MaterialLibrary library;

    public MaterialLevelCountController(MaterialLibrary library) {
        this.library = library;
    }

    @GetMapping
    @ApiResponse(responseCode = "200", description = "The levels that have materials, each with their number.")
    @Refuses({ErrorCode.BAD_REQUEST})
    @Operation(
            summary = "Count the materials by level",
            description = "Returns how many materials the signed-in user has at each level. The levels go from the "
                    + "lowest up, and the materials without a level come last. A level without materials is left out. "
                    + "Archived materials are not counted. The numbers agree with the list of materials.")
    @Parameter(
            name = MaterialController.AUDIENCE,
            in = ParameterIn.QUERY,
            description = MaterialController.AUDIENCE_OF_A_LIST,
            schema =
                    @Schema(
                            type = "string",
                            allowableValues = {"students", "self"}))
    public List<MaterialLevelCountResponse> ownMaterialsByLevel(
            @Parameter(hidden = true) @RequestParam MultiValueMap<String, String> parameters,
            Authentication authentication) {
        return library
                .ownMaterialsByLevel(
                        SignedInUser.from(authentication).id(), parameters.get(MaterialController.AUDIENCE))
                .stream()
                .map(MaterialLevelCountResponse::from)
                .toList();
    }
}
