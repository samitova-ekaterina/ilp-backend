package io.github.samitovaekaterina.ilp.reference.web;

import static io.github.samitovaekaterina.ilp.reference.TestCefrLevels.level;
import static io.github.samitovaekaterina.ilp.reference.TestLanguages.language;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.reference.TestCefrLevels;
import io.github.samitovaekaterina.ilp.reference.TestLanguages;
import io.github.samitovaekaterina.ilp.reference.service.CefrLevelService;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import org.junit.jupiter.api.Test;

class ListsForAnUploadTest {

    @Test
    void everyLanguageOfMaterialsIsReturnedWithItsCodeAndName() {
        LanguageService service = new LanguageService(
                TestLanguages.repositoryOf(language(1, "en", "English"), language(2, "ru", "Russian")));

        assertThat(new StudyLanguageController(service).studyLanguages())
                .containsExactly(new LanguageResponse("en", "English"), new LanguageResponse("ru", "Russian"));
    }

    @Test
    void everyLevelIsReturnedByItsName() {
        CefrLevelService service =
                new CefrLevelService(TestCefrLevels.repositoryOf(level(7, "A2", 2), level(3, "B1", 3)));

        assertThat(new CefrLevelController(service).cefrLevels())
                .containsExactly(new CefrLevelResponse("A2"), new CefrLevelResponse("B1"));
    }
}
