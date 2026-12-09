package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.Locale;

/** The language a letter to a user is written in: the language of the screen of that user. */
final class LetterLanguage {

    private LetterLanguage() {}

    // A language without texts of its own gets the English ones.
    static Locale of(AppUser user, LanguageService languageService) {
        return languageService
                .findCodeById(user.getInterfaceLanguageId())
                .map(Locale::forLanguageTag)
                .orElse(Locale.ENGLISH);
    }
}
