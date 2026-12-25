package io.github.samitovaekaterina.ilp.materials;

import static org.junit.jupiter.api.Assertions.assertAll;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

/** The folder of stored files as the tests see it: what lies there and how a test takes its own files away. */
public final class StoredTestFiles {

    private final Path folder;

    public StoredTestFiles(String folder) {
        this.folder = Path.of(folder);
    }

    public Path file(String key) {
        return folder.resolve(key);
    }

    public List<Path> all() {
        if (!Files.exists(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Deletes every file by its key and names the failures only after the last one. */
    public void deleteByKeys(Collection<String> keys) {
        delete(keys.stream().map(this::file).toList());
    }

    /** Deletes every file and names the failures only after the last one: the others must not stay. */
    public void delete(Collection<Path> files) {
        assertAll(files.stream().map(file -> () -> Files.delete(file)));
    }
}
