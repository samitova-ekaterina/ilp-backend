package io.github.samitovaekaterina.ilp.users.model;

import jakarta.persistence.EnumeratedValue;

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
