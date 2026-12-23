package io.github.samitovaekaterina.ilp.reference.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestUsers;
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

    private TestUsers users;

    @BeforeEach
    void prepareTheUsers() {
        users = new TestUsers(mockMvc, "lists-for-an-upload.test");
    }

    @AfterEach
    void removeTheUsersAndTheAddedLanguages() {
        users.removeAll();
        asOwner()
                .update("DELETE FROM core.recognition_word WHERE language_id IN"
                        + " (SELECT id FROM core.language WHERE code IN ('be', 'lt'))");
        asOwner().update("DELETE FROM core.language WHERE code IN ('be', 'lt')");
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
        // Both are added: without its words the second one is a language of the screen only.
        addLanguage("be", "Belarusian");
        addLanguage("lt", "Lithuanian");
        addWords("be");

        mockMvc.perform(get("/api/v1/study-languages").cookie(users.learner("anna")))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                                [{"code": "be", "name": "Belarusian"}, {"code": "en", "name": "English"}]
                                """, JsonCompareMode.STRICT));
    }

    @Test
    void theListIsReadByOneQueryHoweverManyLanguagesAndWordsThereAre() {
        assertThat(queriesOfTheList()).isEqualTo(1);

        addLanguage("be", "Belarusian");
        addWords("be");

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

    private static void addLanguage(String code, String name) {
        asOwner().update("INSERT INTO core.language (code, name) VALUES (?, ?)", code, name);
    }

    private static void addWords(String code) {
        asOwner()
                .update(
                        "INSERT INTO core.recognition_word (language_id, purpose, phrase)"
                                + " SELECT l.id, w.purpose, w.phrase FROM core.language l"
                                + " CROSS JOIN (VALUES ('exercise_start', 'one'), ('exercise_start', 'two')) AS w"
                                + " (purpose, phrase) WHERE l.code = ?",
                        code);
    }
}
