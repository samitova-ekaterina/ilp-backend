package io.github.samitovaekaterina.ilp.storage.service;

/** The storage could not do its work; every failure of an implementation reaches the caller as this one. */
public class StorageException extends RuntimeException {

    public StorageException(String message) {
        super(message);
    }

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
