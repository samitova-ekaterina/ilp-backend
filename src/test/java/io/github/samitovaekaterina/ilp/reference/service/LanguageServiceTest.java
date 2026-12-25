package io.github.samitovaekaterina.ilp.reference.service;

import static io.github.samitovaekaterina.ilp.reference.TestLanguages.language;
import static io.github.samitovaekaterina.ilp.reference.TestLanguages.repositoryOf;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.reference.model.Language;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LanguageServiceTest {

    private final Language english = language(1, "en", "English");

    private final Language russian = language(2, "ru", "Russian");

    private final LanguageService service = new LanguageService(repositoryOf(english, russian));

    @Test
    void languagesAreReturnedInTheOrderOfTheRepository() {
        List<Language> languages = service.findAll();

        assertThat(languages).containsExactly(english, russian);
    }

    @Test
    void anotherModuleGetsTheRowNumberOfALanguageByItsCode() {
        assertThat(service.findIdByCode("ru")).contains(2L);
        assertThat(service.findIdByCode("en")).contains(1L);
    }

    @Test
    void theLanguagesOfMaterialsAreReadInOneReadingWithTheirRowNumbers() {
        List<String> readings = new ArrayList<>();
        LanguageService counted = new LanguageService(repositoryOf(readings::add, english, russian));

        assertThat(counted.findStudyLanguages())
                .containsExactly(new StudyLanguage(1L, "en", "English"), new StudyLanguage(2L, "ru", "Russian"));
        assertThat(readings).containsExactly("findAllWithRecognitionWords");
    }

    @Test
    void aCodeOfNoLanguageGivesNothing() {
        assertThat(service.findIdByCode("xx")).isEmpty();
    }

    @Test
    void anotherModuleGetsTheCodeOfALanguageByItsRowNumber() {
        assertThat(service.findCodeById(2L)).contains("ru");
        assertThat(service.findCodeById(1L)).contains("en");
    }

    @Test
    void aRowNumberOfNoLanguageGivesNothing() {
        assertThat(service.findCodeById(99L)).isEmpty();
    }

    @Test
    void anotherModuleGetsTheCodesOfSeveralLanguagesByTheirRowNumbersInOneReading() {
        List<String> readings = new ArrayList<>();
        LanguageService counted = new LanguageService(repositoryOf(readings::add, english, russian));

        assertThat(counted.findCodesByIds(List.of(2L, 1L, 99L))).isEqualTo(Map.of(1L, "en", 2L, "ru"));
        assertThat(readings).containsExactly("findByIdIn");
    }
}
