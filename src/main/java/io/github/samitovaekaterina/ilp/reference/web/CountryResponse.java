package io.github.samitovaekaterina.ilp.reference.web;

import io.github.samitovaekaterina.ilp.reference.model.Country;

/** A country in the list of countries. */
public record CountryResponse(String code, String name, int consentAge) {

    static CountryResponse from(Country country) {
        return new CountryResponse(country.getCode(), country.getName(), country.getConsentAge());
    }
}
