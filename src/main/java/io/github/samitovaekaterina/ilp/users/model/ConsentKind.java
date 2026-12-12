package io.github.samitovaekaterina.ilp.users.model;

import jakarta.persistence.EnumeratedValue;

/** The kinds of consent; the word is its value in the database. */
public enum ConsentKind {
    MAIN("main"),
    STATISTICS("statistics");

    @EnumeratedValue
    private final String word;

    ConsentKind(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
