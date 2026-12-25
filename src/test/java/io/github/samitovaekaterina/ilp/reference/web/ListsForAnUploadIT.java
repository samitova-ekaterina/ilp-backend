package io.github.samitovaekaterina.ilp.reference.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.reference.AddedLanguages;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

class ListsForAnUploadIT extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LanguageService languageService;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private final AddedLanguages languages = new AddedLanguages(asOwner());

    private TestUsers users;

    @BeforeEach
    void prepareTheUsers() {
        users = new TestUsers(mockMvc, "lists-for-an-upload.test");
    }

    @AfterEach
    void removeTheUsersAndTheAddedLanguages() {
        users.removeAll();
        languages.removeAll();
    }

    @Test
    void theLevelsGoFromTheLowestToTheHighest() throws Exception {
        mockMvc.perform(get("/api/v1/cefr-levels").cookie(users.learner("anna")))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                                [{"name": "A1"}, {"name": "A2"}, {"name": "B1"},
                                 {"name": "B2"}, {"name": "C1"}, {"name": "C2"}]
                                """, JsonCompareMode.STRICT));
    }

    @Test
    void onlyLanguagesWithRecognitionWordsAreLanguagesOfMaterials() throws Exception {
        languages.add("be", "Belarusian");
        languages.openForMaterials("be");
        // Without the words it is a language of the screen only.
        languages.add("lt", "Lithuanian");

        mockMvc.perform(get("/api/v1/study-languages").cookie(users.learner("anna")))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                                [{"code": "be", "name": "Belarusian"}, {"code": "en", "name": "English"}]
                                """, JsonCompareMode.STRICT));
    }

    @Test
    void theLanguagesOfMaterialsAreSortedByTheirNames() throws Exception {
        // Neither the codes nor the order of adding give this list.
        languages.add("de", "German");
        languages.openForMaterials("de");
        languages.add("be", "Belarusian");
        languages.openForMaterials("be");

        mockMvc.perform(get("/api/v1/study-languages").cookie(users.learner("anna")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name").value(contains("Belarusian", "English", "German")));
    }

    @Test
    void theListIsReadByOneQueryHoweverManyLanguagesAndWordsThereAre() {
        assertThat(queriesOfTheList()).isEqualTo(1);

        languages.add("be", "Belarusian");
        languages.openForMaterials("be");

        assertThat(queriesOfTheList()).isEqualTo(1);
    }

    private long queriesOfTheList() {
        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean before = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            languageService.findStudyLanguages();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(before);
        }
    }
}
