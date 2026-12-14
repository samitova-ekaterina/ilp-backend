package io.github.samitovaekaterina.ilp.groups.model;

import jakarta.persistence.EnumeratedValue;

/** With whom a learner learns, a teacher or an own course; the word is stored in the database. */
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
