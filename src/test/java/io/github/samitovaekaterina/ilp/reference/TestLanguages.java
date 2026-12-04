package io.github.samitovaekaterina.ilp.reference;

import io.github.samitovaekaterina.ilp.reference.model.Language;
import io.github.samitovaekaterina.ilp.reference.repository.LanguageRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.test.util.ReflectionTestUtils;

public final class TestLanguages {

    private TestLanguages() {}

    // The class of the table has no setters on purpose, so a fast test fills its fields directly.
    public static Language language(String code, String name) {
        Language language = new Language() {};
        ReflectionTestUtils.setField(language, "code", code);
        ReflectionTestUtils.setField(language, "name", name);
        return language;
    }

    public static Language language(long id, String code, String name) {
        Language language = language(code, name);
        ReflectionTestUtils.setField(language, "id", id);
        return language;
    }

    /** A repository that holds the given languages in memory, in the given order. */
    public static LanguageRepository repositoryOf(Language... languages) {
        return new LanguageRepository() {
            @Override
            public List<Language> findAllByOrderByNameAsc() {
                return List.of(languages);
            }

            @Override
            public Optional<Language> findByCode(String code) {
                return List.of(languages).stream()
                        .filter(language -> language.getCode().equals(code))
                        .findFirst();
            }

            @Override
            public Optional<Language> findById(Long id) {
                return List.of(languages).stream()
                        .filter(language -> id.equals(language.getId()))
                        .findFirst();
            }
        };
    }
}
