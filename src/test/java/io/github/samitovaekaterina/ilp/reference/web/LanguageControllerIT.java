package io.github.samitovaekaterina.ilp.reference.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.reference.AddedLanguages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

class LanguageControllerIT extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    private final AddedLanguages languages = new AddedLanguages(asOwner());

    @AfterEach
    void removeTheAddedLanguage() {
        languages.removeAll();
    }

    @Test
    void languagesComeFromTheDatabaseSortedByName() throws Exception {
        // Added last and first by its code: only the names put it in the middle.
        languages.add("de", "German");

        mockMvc.perform(get("/api/v1/languages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].code").value("en"))
                .andExpect(jsonPath("$[0].name").value("English"))
                .andExpect(jsonPath("$[1].code").value("de"))
                .andExpect(jsonPath("$[1].name").value("German"))
                .andExpect(jsonPath("$[2].code").value("ru"))
                .andExpect(jsonPath("$[2].name").value("Russian"));
    }
}
