package io.github.samitovaekaterina.ilp.reference.web;

import io.github.samitovaekaterina.ilp.reference.model.Country;
import io.swagger.v3.oas.annotations.media.Schema;

/** A country in the list of countries. */
public record CountryResponse(
        String code,
        String name,

        @Schema(description = "The age in years from which a user of this country may register.")
        int consentAge) {

    static CountryResponse from(Country country) {
        return new CountryResponse(country.getCode(), country.getName(), country.getConsentAge());
    }
}
