package io.github.samitovaekaterina.ilp.reference.web;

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
    void removeTheAddedCountry() {
        asOwner().update("DELETE FROM core.country WHERE code = 'AT'");
    }

    @Test
    void countriesComeFromTheDatabaseSortedByNameWithoutSignIn() throws Exception {
        // Added last but first by the alphabet: without the sorting it would stand at the end of the list.
        asOwner().update("INSERT INTO core.country (name, code, consent_age) VALUES ('Austria', 'AT', 14)");

        mockMvc.perform(get("/api/v1/countries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].code").value("AT"))
                .andExpect(jsonPath("$[0].name").value("Austria"))
                .andExpect(jsonPath("$[0].consentAge").value(14))
                .andExpect(jsonPath("$[1].code").value("LT"))
                .andExpect(jsonPath("$[1].name").value("Lithuania"))
                .andExpect(jsonPath("$[1].consentAge").value(14))
                .andExpect(jsonPath("$[0].length()").value(3));
    }
}
