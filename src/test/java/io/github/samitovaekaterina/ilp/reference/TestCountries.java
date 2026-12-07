package io.github.samitovaekaterina.ilp.reference;

import io.github.samitovaekaterina.ilp.reference.model.Country;
import io.github.samitovaekaterina.ilp.reference.repository.CountryRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.test.util.ReflectionTestUtils;

public final class TestCountries {

    private TestCountries() {}

    // The class of the table has no setters on purpose, so a fast test fills its fields directly.
    public static Country country(String code, String name, int consentAge) {
        Country country = new Country() {};
        ReflectionTestUtils.setField(country, "code", code);
        ReflectionTestUtils.setField(country, "name", name);
        ReflectionTestUtils.setField(country, "consentAge", consentAge);
        return country;
    }

    public static Country country(long id, String code, String name, int consentAge) {
        Country country = country(code, name, consentAge);
        ReflectionTestUtils.setField(country, "id", id);
        return country;
    }

    /** A repository that holds the given countries in memory, in the given order. */
    public static CountryRepository repositoryOf(Country... countries) {
        return new CountryRepository() {
            @Override
            public List<Country> findAllByOrderByNameAsc() {
                return List.of(countries);
            }

            @Override
            public Optional<Country> findByCode(String code) {
                return List.of(countries).stream()
                        .filter(country -> country.getCode().equals(code))
                        .findFirst();
            }
        };
    }
}
