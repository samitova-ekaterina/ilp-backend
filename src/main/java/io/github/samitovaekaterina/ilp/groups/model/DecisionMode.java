package io.github.samitovaekaterina.ilp.groups.model;

import jakarta.persistence.EnumeratedValue;

/** Who decides a change of a learning link: the person or the system; the word is its value in the database. */
public enum DecisionMode {
    SELF("self"),
    SYSTEM("system");

    @EnumeratedValue
    private final String word;

    DecisionMode(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
