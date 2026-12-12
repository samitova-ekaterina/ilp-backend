package io.github.samitovaekaterina.ilp.reference.web;

import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The list of languages a person chooses the language of the screen from. */
@RestController
@RequestMapping("/api/v1/languages")
public class LanguageController {

    private final LanguageService languageService;

    public LanguageController(LanguageService languageService) {
        this.languageService = languageService;
    }

    @GetMapping
    public List<LanguageResponse> findAll() {
        return languageService.findAll().stream().map(LanguageResponse::from).toList();
    }
}
