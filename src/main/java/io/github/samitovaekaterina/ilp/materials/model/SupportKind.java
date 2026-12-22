package io.github.samitovaekaterina.ilp.materials.model;

import jakarta.persistence.EnumeratedValue;

/** What a supporting material is; the word is its value in the database. */
public enum SupportKind {
    TEXT("text"),
    VIDEO("video"),
    AUDIO("audio");

    @EnumeratedValue
    private final String word;

    SupportKind(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
