package io.github.samitovaekaterina.ilp.reference.service;

import static io.github.samitovaekaterina.ilp.reference.TestCountries.country;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.reference.model.Country;
import java.util.List;
import org.junit.jupiter.api.Test;

class CountryServiceTest {

    @Test
    void countriesAreReturnedInTheOrderOfTheRepository() {
        Country germany = country("DE", "Germany", 16);
        Country lithuania = country("LT", "Lithuania", 14);
        CountryService service = new CountryService(() -> List.of(germany, lithuania));

        List<Country> countries = service.findAll();

        assertThat(countries).containsExactly(germany, lithuania);
    }
}
