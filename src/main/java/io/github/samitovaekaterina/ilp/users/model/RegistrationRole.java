package io.github.samitovaekaterina.ilp.users.model;

import jakarta.persistence.EnumeratedValue;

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
