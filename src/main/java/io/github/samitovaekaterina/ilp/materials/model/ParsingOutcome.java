package io.github.samitovaekaterina.ilp.materials.model;

import jakarta.persistence.EnumeratedValue;

/** How a run of parsing ended; the word is its value in the database. */
public enum ParsingOutcome {
    COMPLETED("completed"),
    TIMED_OUT("timed_out"),
    TEXT_NOT_EXTRACTED("text_not_extracted"),
    FAILED("failed");

    @EnumeratedValue
    private final String word;

    ParsingOutcome(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
