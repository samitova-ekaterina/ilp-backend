package io.github.samitovaekaterina.ilp.storage.service;

import java.io.InputStream;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;

/** Keeps files outside the database; the rest of the code does not know where they lie. */
public interface FileStorage {

    /**
     * Stores the file under a new key and returns the key. The key is made by the server and holds nothing from the
     * name the user gave to the file. The database keeps it to find the file again. The caller gives a content
     * that opens a new stream every time. A storage may read it again to repeat a request. Refuses
     * {@link InputStreamResource}, whose stream is read only once.
     */
    String put(FileKind kind, Resource content);

    /**
     * Opens a stored file for reading. The key is one that was given when a file was stored. Refuses a key of any other
     * form. A file that is not there ends in {@link StoredFileNotFoundException}. The caller closes the stream. A
     * connection lost while the file is read ends in an {@link java.io.IOException} of the stream.
     */
    InputStream open(String key);

    /**
     * Deletes a stored file. The key is one that was given when a file was stored. Refuses a key of any other form. A
     * file that is not there any more is not a mistake.
     */
    void delete(String key);

    /**
     * Checks that the storage can be reached now. A storage that cannot ends in {@link StorageException}. Nothing is
     * stored, so the check does not show that a file can be written.
     */
    void checkAccess();

    /**
     * Stops a content that is known to be read only once. Refuses {@link InputStreamResource}. Any other content is not
     * checked, and the caller answers for it.
     */
    static void requireReadableAgain(Resource content) {
        // Not by Resource.isOpen(): the file of an upload answers yes there too, and it can be opened again.
        if (content instanceof InputStreamResource) {
            throw new IllegalArgumentException("The content of a file to store must be readable more than once");
        }
    }
}
