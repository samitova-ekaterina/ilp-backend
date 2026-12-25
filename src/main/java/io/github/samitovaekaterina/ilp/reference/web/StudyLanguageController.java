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

/** The list of languages a user chooses the language of a material from. */
@RestController
@Tag(name = "Languages")
@RequestMapping("/api/v1/study-languages")
public class StudyLanguageController {

    private final LanguageService languageService;

    public StudyLanguageController(LanguageService languageService) {
        this.languageService = languageService;
    }

    @GetMapping
    @ApiResponse(responseCode = "200", description = "The list of languages, sorted by name.")
    @Refuses({})
    @Operation(
            summary = "List the languages of materials",
            description = "Returns the languages a material may be uploaded in.")
    public List<LanguageResponse> studyLanguages() {
        return languageService.findStudyLanguages().stream()
                .map(LanguageResponse::from)
                .toList();
    }
}
