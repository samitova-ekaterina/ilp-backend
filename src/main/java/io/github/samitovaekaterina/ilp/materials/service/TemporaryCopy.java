package io.github.samitovaekaterina.ilp.materials.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;

/** A copy of an uploaded file on the disk while the upload lasts: the reader of PDF needs a file. */
final class TemporaryCopy implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(TemporaryCopy.class);

    private final Path path;

    private TemporaryCopy(Path path) {
        this.path = path;
    }

    static TemporaryCopy of(Resource content, Path folder) {
        try {
            // Made anew each time: the system may clean its temporary files while the application works.
            Files.createDirectories(folder);
            TemporaryCopy copy = new TemporaryCopy(Files.createTempFile(folder, "upload-", ".pdf"));
            try (InputStream bytes = content.getInputStream()) {
                Files.copy(bytes, copy.path, StandardCopyOption.REPLACE_EXISTING);
                return copy;
            } catch (IOException | RuntimeException e) {
                copy.close();
                throw e;
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The uploaded file cannot be copied to the disk", e);
        }
    }

    Path path() {
        return path;
    }

    // A copy that stays must not turn an upload that is already saved into an error.
    @Override
    public void close() {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("A temporary copy of an uploaded file was not deleted", e);
        }
    }
}
