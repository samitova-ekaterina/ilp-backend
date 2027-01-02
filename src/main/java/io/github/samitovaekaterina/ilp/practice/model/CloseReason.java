package io.github.samitovaekaterina.ilp.practice.model;

import jakarta.persistence.EnumeratedValue;

/** Why an issued task is no longer open; the word is stored in the database. */
public enum CloseReason {
    ANSWERED("answered"),
    WITHDRAWN("withdrawn");

    @EnumeratedValue
    private final String word;

    CloseReason(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
