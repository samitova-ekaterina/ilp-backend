package io.github.samitovaekaterina.ilp.users.model;

import jakarta.persistence.EnumeratedValue;

/** The age group a person registers in; the word is its value in the database and in the API. */
public enum AgeGroup {
    FROM_14_TO_17("14-17"),
    ADULT("adult");

    @EnumeratedValue
    private final String word;

    AgeGroup(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
