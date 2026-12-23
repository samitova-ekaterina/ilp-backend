package io.github.samitovaekaterina.ilp.materials.model;

import jakarta.persistence.EnumeratedValue;

/** How far the parsing of a material has come; the word is its value in the database. */
public enum ProcessingStatus {
    PROCESSING("processing"),
    PARSED("parsed"),
    TEXT_NOT_EXTRACTED("text_not_extracted"),
    NOT_PARSED("not_parsed");

    @EnumeratedValue
    private final String word;

    ProcessingStatus(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
