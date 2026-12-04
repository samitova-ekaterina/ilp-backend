package io.github.samitovaekaterina.ilp.users.model;

import jakarta.persistence.EnumeratedValue;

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
