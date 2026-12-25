package io.github.samitovaekaterina.ilp.reference.web;

import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.reference.service.CefrLevelService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The list of levels a user chooses the level of a material from. */
@RestController
@Tag(name = "Levels")
@RequestMapping("/api/v1/cefr-levels")
public class CefrLevelController {

    private final CefrLevelService cefrLevelService;

    public CefrLevelController(CefrLevelService cefrLevelService) {
        this.cefrLevelService = cefrLevelService;
    }

    @GetMapping
    @ApiResponse(responseCode = "200", description = "The list of levels, from the lowest to the highest.")
    @Refuses({})
    @Operation(
            summary = "List the levels",
            description = "Returns the levels of language proficiency a material may have.")
    public List<CefrLevelResponse> cefrLevels() {
        return cefrLevelService.findAll().stream()
                .map(level -> new CefrLevelResponse(level.name()))
                .toList();
    }
}
