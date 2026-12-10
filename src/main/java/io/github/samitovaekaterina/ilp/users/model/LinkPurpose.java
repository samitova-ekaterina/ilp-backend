package io.github.samitovaekaterina.ilp.users.model;

import jakarta.persistence.EnumeratedValue;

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
