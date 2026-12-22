package io.github.samitovaekaterina.ilp.storage.disk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.storage.service.FileKind;
import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import io.github.samitovaekaterina.ilp.storage.service.FileStorageContract;
import io.github.samitovaekaterina.ilp.storage.service.StorageException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.AbstractResource;
import org.springframework.core.io.Resource;

class DiskFileStorageTest extends FileStorageContract {

    @TempDir
    private Path outside;

    private Path folder;

    private DiskFileStorage storage;

    @BeforeEach
    void startWithAFolderThatIsNotThereYet() {
        folder = outside.resolve("not").resolve("there").resolve("yet");
        storage = new DiskFileStorage(folder);
    }

    @Override
    protected FileStorage storage() {
        return storage;
    }

    @Test
    void theFolderIsMadeAtTheStart() {
        assertThat(folder).isDirectory();
    }

    @Test
    void aFileLiesInTheFolderUnderItsKey() {
        String key = storage.put(FileKind.MATERIAL, file(text("a lesson")));

        assertThat(folder.resolve(key)).hasBinaryContent(text("a lesson"));
    }

    @Test
    void aFileCutInTheMiddleIsAFailureAndLeavesNothingBehind() throws IOException {
        assertThatThrownBy(() -> storage.put(FileKind.MATERIAL, cutInTheMiddle()))
                .isInstanceOf(StorageException.class)
                .hasMessageMatching("The file materials/\\S+\\.pdf could not be stored")
                .hasRootCauseMessage("The connection was cut");
        assertThat(filesIn(folder)).isEmpty();
    }

    @Test
    void theStorageDoesNotStartWhenTheFolderCannotBeMade() throws IOException {
        Path taken = Files.createFile(outside.resolve("taken"));

        assertThatThrownBy(() -> new DiskFileStorage(taken))
                .isInstanceOf(StorageException.class)
                .hasMessageContaining(taken.toString());
    }

    @Test
    void aFileThatCannotBeDeletedIsAFailure() throws IOException {
        // A folder with a file in it cannot be deleted as a file, on any system.
        String key = "materials/3f2b8c1e-5d47-4a90-8b6e-0c9d1a2b3c4d.pdf";
        Files.createDirectories(folder.resolve(key).resolve("inside"));

        assertThatThrownBy(() -> storage.delete(key))
                .isInstanceOf(StorageException.class)
                .hasMessageContaining(key);
    }

    @Test
    void withoutItsFolderTheStorageDoesNotPassTheCheckOfAccess() throws IOException {
        Files.delete(folder);

        assertThatThrownBy(storage::checkAccess)
                .isInstanceOf(StorageException.class)
                .hasMessageContaining("missing");
    }

    @Test
    void aFolderDeletedWhileTheApplicationRunsIsMadeAnewByTheNextFile() throws IOException {
        Files.delete(folder);

        storage.put(FileKind.MATERIAL, file(text("a lesson")));

        assertThatCode(storage::checkAccess).doesNotThrowAnyException();
    }

    private static List<Path> filesIn(Path folder) throws IOException {
        try (Stream<Path> paths = Files.walk(folder)) {
            return paths.filter(Files::isRegularFile).toList();
        }
    }

    // Gives the beginning of a file and then fails, as a lost connection does.
    private static Resource cutInTheMiddle() {
        return new AbstractResource() {
            @Override
            public String getDescription() {
                return "a file cut in the middle";
            }

            @Override
            public InputStream getInputStream() {
                InputStream cut = new InputStream() {
                    @Override
                    public int read() throws IOException {
                        throw new IOException("The connection was cut");
                    }
                };
                return new SequenceInputStream(new ByteArrayInputStream(new byte[100_000]), cut);
            }
        };
    }
}
