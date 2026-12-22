package io.github.samitovaekaterina.ilp.storage.service;

/** The storage could not do what it was asked for; the message says what that was. */
public class StorageException extends RuntimeException {

    public StorageException(String message) {
        super(message);
    }

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
