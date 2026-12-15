package io.github.samitovaekaterina.ilp.reference.web;

import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The list of languages a user chooses the language of the screen from. */
@RestController
@Tag(name = "Languages")
@RequestMapping("/api/v1/languages")
public class LanguageController {

    private final LanguageService languageService;

    public LanguageController(LanguageService languageService) {
        this.languageService = languageService;
    }

    @GetMapping
    @ApiResponse(responseCode = "200", description = "The list of languages, sorted by name.")
    @Refuses({})
    @Operation(
            summary = "List the languages",
            description = "Returns the languages of the screen to choose from at registration and in the settings.")
    public List<LanguageResponse> findAll() {
        return languageService.findAll().stream().map(LanguageResponse::from).toList();
    }
}
