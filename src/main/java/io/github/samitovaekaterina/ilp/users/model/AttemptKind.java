package io.github.samitovaekaterina.ilp.users.model;

import jakarta.persistence.EnumeratedValue;

public enum AttemptKind {
    SIGN_IN("sign_in"),
    REGISTRATION("registration"),
    LETTER_REQUEST("letter_request"),
    PASSWORD_CHECK("password_check");

    @EnumeratedValue
    private final String word;

    AttemptKind(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
