package io.github.samitovaekaterina.ilp.storage.service;

/** There is no file under this key in the storage. */
public class StoredFileNotFoundException extends StorageException {

    public StoredFileNotFoundException(String key, Throwable cause) {
        super("There is no stored file " + key, cause);
    }
}
