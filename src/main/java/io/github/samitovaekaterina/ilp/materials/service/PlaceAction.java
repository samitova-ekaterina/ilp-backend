package io.github.samitovaekaterina.ilp.materials.service;

/** What the author can do with a flagged place; the word is its value in the answers of the API. */
public enum PlaceAction {
    CONFIRM("confirm"),
    CORRECT("correct"),
    EXCLUDE("exclude");

    private final String word;

    PlaceAction(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
