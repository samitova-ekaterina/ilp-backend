package io.github.samitovaekaterina.ilp.reference;

import io.github.samitovaekaterina.ilp.reference.model.Language;
import io.github.samitovaekaterina.ilp.reference.repository.LanguageRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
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
        return repositoryOf(reading -> {}, languages);
    }

    /** The same, and it tells each reading by the name of its method. */
    public static LanguageRepository repositoryOf(Consumer<String> readings, Language... languages) {
        return new LanguageRepository() {
            @Override
            public List<Language> findAllByOrderByNameAsc() {
                readings.accept("findAllByOrderByNameAsc");
                return List.of(languages);
            }

            // Every language of a fast test has recognition words; which ones have them, the database tells.
            @Override
            public List<Language> findAllWithRecognitionWords() {
                readings.accept("findAllWithRecognitionWords");
                return List.of(languages);
            }

            @Override
            public Optional<Language> findByCode(String code) {
                readings.accept("findByCode");
                return List.of(languages).stream()
                        .filter(language -> language.getCode().equals(code))
                        .findFirst();
            }

            @Override
            public Optional<Language> findById(Long id) {
                readings.accept("findById");
                return List.of(languages).stream()
                        .filter(language -> id.equals(language.getId()))
                        .findFirst();
            }

            @Override
            public List<Language> findByIdIn(Collection<Long> ids) {
                readings.accept("findByIdIn");
                return List.of(languages).stream()
                        .filter(language -> ids.stream().anyMatch(id -> id.equals(language.getId())))
                        .toList();
            }
        };
    }
}
