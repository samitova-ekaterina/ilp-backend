package io.github.samitovaekaterina.ilp.users.service;

/** Why a new password is refused; the code is the permanent name the front end gets. */
public enum PasswordFault {
    SIZE("size"),
    COMPROMISED("compromised");

    private final String code;

    PasswordFault(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
