package io.github.samitovaekaterina.ilp.users.model;

import jakarta.persistence.EnumeratedValue;

/** The role chosen at registration; the word is its value in the database and in the API. */
public enum RegistrationRole {
    TEACHER("teacher"),
    LEARNER("learner");

    @EnumeratedValue
    private final String word;

    RegistrationRole(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
