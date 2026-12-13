package io.github.samitovaekaterina.ilp.groups.model;

import jakarta.persistence.EnumeratedValue;

/** With whom a learner learns: with a teacher or with an own course; the word is its value in the database. */
public enum LinkKind {
    WITH_TEACHER("with_teacher"),
    SELF_DIRECTED("self_directed");

    @EnumeratedValue
    private final String word;

    LinkKind(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
