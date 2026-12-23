package io.github.samitovaekaterina.ilp.materials.model;

import jakarta.persistence.EnumeratedValue;

/** What the author has done about a flag; the word is its value in the database. */
public enum FlagStatus {
    PENDING("pending"),
    CONFIRMED("confirmed"),
    CORRECTED("corrected");

    @EnumeratedValue
    private final String word;

    FlagStatus(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
