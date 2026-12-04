package io.github.samitovaekaterina.ilp.reference.service;

/** What another module may know about a country: the number of its row and the age of consent. */
public record CountryInfo(Long id, int consentAge) {}
