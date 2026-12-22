package io.github.samitovaekaterina.ilp.storage.disk;

import io.github.samitovaekaterina.ilp.storage.service.FileKind;
import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import io.github.samitovaekaterina.ilp.storage.service.StorageException;
import io.github.samitovaekaterina.ilp.storage.service.StoredFileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;

/** Keeps files in a folder on disk: for the computer of a developer and for tests. */
public class DiskFileStorage implements FileStorage {

    private static final Logger log = LoggerFactory.getLogger(DiskFileStorage.class);

    private final Path folder;

    /** Creates the folder when it is not there yet. */
    public DiskFileStorage(Path folder) {
        this.folder = folder;
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            throw new StorageException("The folder of the file storage could not be created: " + folder, e);
        }
    }

    @Override
    public String put(FileKind kind, Resource content) {
        FileStorage.requireReadableAgain(content);
        String key = kind.newKey();
        Path file = folder.resolve(key);
        boolean stored = false;
        try {
            copy(content, file);
            stored = true;
            return key;
        } catch (IOException | UncheckedIOException e) {
            throw new StorageException("The file " + key + " could not be stored", e);
        } finally {
            if (!stored) {
                deleteThePart(file);
            }
        }
    }

    @Override
    public InputStream open(String key) {
        FileKind.requireKey(key);
        try {
            return Files.newInputStream(folder.resolve(key));
        } catch (NoSuchFileException e) {
            requireFolder();
            throw new StoredFileNotFoundException(key);
        } catch (IOException e) {
            throw new StorageException("The stored file " + key + " could not be opened", e);
        }
    }

    @Override
    public void delete(String key) {
        FileKind.requireKey(key);
        try {
            if (!Files.deleteIfExists(folder.resolve(key))) {
                requireFolder();
            }
        } catch (IOException e) {
            throw new StorageException("The stored file " + key + " could not be deleted", e);
        }
    }

    @Override
    public void checkAccess() {
        requireFolder();
        if (!Files.isWritable(folder)) {
            throw new StorageException("The folder of the file storage cannot be written to: " + folder);
        }
    }

    // Without the folder nothing is known of its files: they may all be there again when the folder comes back.
    private void requireFolder() {
        if (!Files.isDirectory(folder)) {
            throw new StorageException("The folder of the file storage is missing: " + folder);
        }
    }

    private static void copy(Resource content, Path file) throws IOException {
        try (InputStream bytes = content.getInputStream()) {
            Files.createDirectories(file.getParent());
            Files.copy(bytes, file);
        }
    }

    // The key of a file cut in the middle is known to nobody, so nobody else would ever delete the part.
    private static void deleteThePart(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("A part of a file that was not stored could not be deleted: {}", file);
        }
    }
}
