package io.github.samitovaekaterina.ilp.storage.service;

import java.io.InputStream;
import org.springframework.core.io.Resource;

/** Keeps files outside the database; the rest of the code does not know where they lie. */
public interface FileStorage {

    /**
     * Stores the file under a new key and returns the key. The key is made by the server and holds nothing from the
     * name the user gave to the file. The database keeps it to find the file again.
     */
    String put(FileKind kind, Resource content);

    /**
     * Opens a stored file for reading. The caller closes the stream. A connection lost while the file is read ends in
     * an {@link java.io.IOException} of the stream.
     */
    InputStream open(String key);

    /** Deletes a stored file. A file that is not there any more is not a mistake. */
    void delete(String key);

    /** Checks that files can be stored now. When they cannot, it throws {@link StorageException}. */
    void checkAccess();
}
