package io.github.samitovaekaterina.ilp.reference.service;

/** A value does not fit the schema of its exercise type, so it must not be saved. */
public class InvalidBodyException extends RuntimeException {

    public InvalidBodyException(String message) {
        super(message);
    }

    public InvalidBodyException(String message, Throwable cause) {
        super(message, cause);
    }
}
