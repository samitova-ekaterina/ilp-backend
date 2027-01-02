package io.github.samitovaekaterina.ilp.materials.service;

import java.util.Arrays;
import java.util.Optional;

/** What an approval asks for, all exercises or only those ready now, with the word of the request. */
enum ApprovalMode {
    ALL("all"),
    READY("ready");

    private final String word;

    ApprovalMode(String word) {
        this.word = word;
    }

    /** Finds a mode by its word. No word at all means all exercises. */
    static Optional<ApprovalMode> of(String word) {
        if (word == null) {
            return Optional.of(ALL);
        }
        return Arrays.stream(values()).filter(mode -> mode.word.equals(word)).findFirst();
    }
}
