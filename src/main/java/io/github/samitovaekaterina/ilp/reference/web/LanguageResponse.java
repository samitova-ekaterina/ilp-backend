package io.github.samitovaekaterina.ilp.reference.web;

import io.github.samitovaekaterina.ilp.reference.model.Language;
import io.github.samitovaekaterina.ilp.reference.service.StudyLanguage;

/** A language in the list of languages. */
public record LanguageResponse(String code, String name) {

    static LanguageResponse from(Language language) {
        return new LanguageResponse(language.getCode(), language.getName());
    }

    static LanguageResponse from(StudyLanguage language) {
        return new LanguageResponse(language.code(), language.name());
    }
}
