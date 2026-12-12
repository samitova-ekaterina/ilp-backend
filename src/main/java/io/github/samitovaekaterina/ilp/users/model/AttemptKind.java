package io.github.samitovaekaterina.ilp.users.model;

import jakarta.persistence.EnumeratedValue;

/** The kinds of attempts counted for pauses; the word is its value in the database. */
public enum AttemptKind {
    SIGN_IN("sign_in"),
    REGISTRATION("registration"),
    LETTER_REQUEST("letter_request"),
    PASSWORD_CHECK("password_check"),
    INVITATION_CODE("invitation_code");

    @EnumeratedValue
    private final String word;

    AttemptKind(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
