package io.github.samitovaekaterina.ilp.storage;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.storage.disk.DiskFileStorage;
import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StorageConfigTest {

    @TempDir
    private Path temporary;

    @Test
    void theKindDiskGivesTheFolderFromTheSettingsAndNamesItInTheLog() {
        Path folder = temporary.resolve("files");
        StorageSettings settings =
                new StorageSettings(StorageKind.DISK, new StorageSettings.Disk(temporary + "/other/../files"));

        try (CapturedLog log = CapturedLog.of(StorageConfig.class)) {
            FileStorage storage = new StorageConfig().fileStorage(settings);

            assertThat(storage).isInstanceOf(DiskFileStorage.class);
            assertThat(folder).isDirectory();
            assertThat(log.lines()).containsExactly("INFO Files are stored in a folder on disk: " + folder);
        }
    }
}
