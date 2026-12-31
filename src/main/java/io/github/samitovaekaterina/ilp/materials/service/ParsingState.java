package io.github.samitovaekaterina.ilp.materials.service;

/** Where a material that is still processed stands, with the word of the answer. */
public enum ParsingState {
    QUEUED("queued"),
    PARSING("parsing");

    private final String word;

    ParsingState(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
