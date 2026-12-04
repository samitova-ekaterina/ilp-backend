package io.github.samitovaekaterina.ilp.reference;

import io.github.samitovaekaterina.ilp.reference.model.Country;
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
}
