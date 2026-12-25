package io.github.samitovaekaterina.ilp.materials.service;

import java.util.Arrays;
import java.util.Optional;

/** Whom a material is for, the learners of its teacher or the user alone, with the word of the form. */
public enum Audience {
    STUDENTS("students"),
    SELF("self");

    private final String word;

    Audience(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }

    static Optional<Audience> of(String word) {
        return Arrays.stream(values())
                .filter(audience -> audience.word.equals(word))
                .findFirst();
    }
}
