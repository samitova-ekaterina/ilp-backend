package io.github.samitovaekaterina.ilp.reference.service;

import static io.github.samitovaekaterina.ilp.reference.TestCountries.country;
import static io.github.samitovaekaterina.ilp.reference.TestCountries.repositoryOf;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.reference.model.Country;
import java.util.List;
import org.junit.jupiter.api.Test;

class CountryServiceTest {

    private final Country germany = country(7, "DE", "Germany", 16);

    private final Country lithuania = country(3, "LT", "Lithuania", 14);

    private final CountryService service = new CountryService(repositoryOf(germany, lithuania));

    @Test
    void countriesAreReturnedInTheOrderOfTheRepository() {
        List<Country> countries = service.findAll();

        assertThat(countries).containsExactly(germany, lithuania);
    }

    @Test
    void anotherModuleGetsTheRowNumberAndTheAgeOfConsentOfACountryByItsCode() {
        assertThat(service.findByCode("DE")).contains(new CountryInfo(7L, 16));
        assertThat(service.findByCode("LT")).contains(new CountryInfo(3L, 14));
    }

    @Test
    void aCodeOfNoCountryGivesNothing() {
        assertThat(service.findByCode("XX")).isEmpty();
    }
}
