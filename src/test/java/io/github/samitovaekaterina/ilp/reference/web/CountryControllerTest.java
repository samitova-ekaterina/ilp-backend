package io.github.samitovaekaterina.ilp.reference.web;

import static io.github.samitovaekaterina.ilp.reference.TestCountries.country;
import static io.github.samitovaekaterina.ilp.reference.TestCountries.repositoryOf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.reference.service.CountryService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class CountryControllerTest {

    @Test
    void everyCountryIsReturnedWithItsCodeNameAndAgeOfConsentOnly() throws Exception {
        CountryService service =
                new CountryService(repositoryOf(country("DE", "Germany", 16), country("LT", "Lithuania", 14)));
        MockMvc mockMvc =
                MockMvcBuilders.standaloneSetup(new CountryController(service)).build();

        mockMvc.perform(get("/api/v1/countries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].code").value("DE"))
                .andExpect(jsonPath("$[0].name").value("Germany"))
                .andExpect(jsonPath("$[0].consentAge").value(16))
                .andExpect(jsonPath("$[1].code").value("LT"))
                .andExpect(jsonPath("$[1].name").value("Lithuania"))
                .andExpect(jsonPath("$[1].consentAge").value(14))
                .andExpect(jsonPath("$[0].length()").value(3));
    }
}
