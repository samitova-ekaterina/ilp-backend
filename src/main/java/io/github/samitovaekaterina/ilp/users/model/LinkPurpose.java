package io.github.samitovaekaterina.ilp.users.model;

import jakarta.persistence.EnumeratedValue;

/** What a link from a letter is for; the word is its value in the database. */
public enum LinkPurpose {
    EMAIL_CONFIRMATION("email_confirmation"),
    PASSWORD_RESET("password_reset");

    @EnumeratedValue
    private final String word;

    LinkPurpose(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
