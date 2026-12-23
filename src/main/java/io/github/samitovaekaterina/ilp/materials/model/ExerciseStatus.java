package io.github.samitovaekaterina.ilp.materials.model;

import jakarta.persistence.EnumeratedValue;

/** Whether the author has approved an exercise; the word is its value in the database. */
public enum ExerciseStatus {
    DRAFT("draft"),
    APPROVED("approved");

    @EnumeratedValue
    private final String word;

    ExerciseStatus(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
