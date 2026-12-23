package io.github.samitovaekaterina.ilp.reference.service;

/** The sections of a schema: the part shared by the tasks of an exercise, a task body and an answer. */
public enum BodySection {
    SHARED_BODY("shared_body"),
    BODY("body"),
    ANSWER_CONTENT("answer_content");

    private final String word;

    BodySection(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
