package io.github.samitovaekaterina.ilp.materials;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StoredTestFilesTest {

    @Test
    void aFileThatIsGoneIsToldAndDoesNotKeepTheOthers(@TempDir Path folder) throws IOException {
        Files.createFile(folder.resolve("second"));
        Files.createFile(folder.resolve("third"));
        StoredTestFiles stored = new StoredTestFiles(folder.toString());

        assertThatThrownBy(() -> stored.deleteByKeys(List.of("first", "second", "third")))
                .hasMessageContaining("1 failure")
                .hasMessageContaining("first");

        assertThat(stored.all()).isEmpty();
    }

    @Test
    void aFolderThatIsNotThereHoldsNothing(@TempDir Path folder) {
        assertThat(new StoredTestFiles(folder.resolve("none").toString()).all()).isEmpty();
    }
}
