package io.github.samitovaekaterina.ilp.storage.service;

/** The key was not made by the server, so the storage does not look for a file under it. */
public class StorageKeyException extends StorageException {

    // The key itself is left out: it may be anything, and the message goes to the log.
    public StorageKeyException() {
        super("The key does not have the form of a key made by the server");
    }
}
