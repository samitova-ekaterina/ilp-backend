package io.github.samitovaekaterina.ilp.reference.web;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

class CountryControllerIT extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @AfterEach
    void removeTheAddedCountries() {
        asOwner().update("DELETE FROM core.country WHERE code IN ('HR', 'LV')");
    }

    @Test
    void countriesComeFromTheDatabaseSortedByNameWithoutSignIn() throws Exception {
        // Neither the codes, the ages nor the order of adding give this list.
        asOwner()
                .update("INSERT INTO core.country (name, code, consent_age)"
                        + " VALUES ('Croatia', 'HR', 16), ('Latvia', 'LV', 13)");

        mockMvc.perform(get("/api/v1/countries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code").value(contains("HR", "LV", "LT")))
                .andExpect(jsonPath("$[*].name").value(contains("Croatia", "Latvia", "Lithuania")))
                .andExpect(jsonPath("$[*].consentAge").value(contains(16, 13, 14)))
                .andExpect(jsonPath("$[0].length()").value(3));
    }
}
