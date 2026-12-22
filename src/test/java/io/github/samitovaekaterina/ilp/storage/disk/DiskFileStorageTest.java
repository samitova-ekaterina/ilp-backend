package io.github.samitovaekaterina.ilp.storage.disk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.storage.service.FileKind;
import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import io.github.samitovaekaterina.ilp.storage.service.FileStorageContract;
import io.github.samitovaekaterina.ilp.storage.service.StorageException;
import io.github.samitovaekaterina.ilp.storage.service.StoredFileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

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

    @ParameterizedTest
    @MethodSource("failuresOfReading")
    void aFileCutInTheMiddleLeavesNothingBehindAndKeepsTheReason(Exception failure) throws IOException {
        assertThatThrownBy(() -> storage.put(FileKind.MATERIAL, cutInTheMiddle(failure)))
                .isInstanceOf(StorageException.class)
                .hasMessageMatching("The file materials/\\S+\\.pdf could not be stored")
                .hasRootCauseMessage("The connection was cut");
        assertThat(filesIn(folder)).isEmpty();
    }

    @Test
    void aFailureOfAnyOtherKindLeavesNothingBehindEither() throws IOException {
        IllegalStateException failure = new IllegalStateException("The content broke");

        assertThatThrownBy(() -> storage.put(FileKind.MATERIAL, cutInTheMiddle(failure)))
                .isSameAs(failure);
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
    void withoutItsFolderTheStorageDoesNotSayThatAFileIsGone() throws IOException {
        String key = store(file(text("a lesson")));
        Path away = folder.resolveSibling("away");
        Files.move(folder, away);

        assertThatThrownBy(() -> storage.open(key))
                .isExactlyInstanceOf(StorageException.class)
                .hasMessageContaining("missing");
        assertThatThrownBy(() -> storage.delete(key))
                .isExactlyInstanceOf(StorageException.class)
                .hasMessageContaining("missing");

        Files.move(away, folder);
        assertThat(read(key)).isEqualTo(text("a lesson"));
    }

    @Test
    void inAFolderWithoutAnyFileAFileIsNotFoundAndDeletingItIsNotAMistake() {
        String key = FileKind.MATERIAL.newKey();

        assertThatThrownBy(() -> storage.open(key)).isInstanceOf(StoredFileNotFoundException.class);
        assertThatCode(() -> storage.delete(key)).doesNotThrowAnyException();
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
}
