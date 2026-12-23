package io.github.samitovaekaterina.ilp.materials.model;

import jakarta.persistence.EnumeratedValue;

/** Where a supporting material comes from; the word is its value in the database. */
public enum SupportOrigin {
    DOCUMENT("document"),
    MISSING("missing"),
    AUTHOR("author");

    @EnumeratedValue
    private final String word;

    SupportOrigin(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
