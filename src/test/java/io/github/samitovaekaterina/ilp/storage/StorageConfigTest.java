package io.github.samitovaekaterina.ilp.storage;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.storage.disk.DiskFileStorage;
import io.github.samitovaekaterina.ilp.storage.s3.S3FileStorage;
import io.github.samitovaekaterina.ilp.storage.s3.S3Settings;
import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StorageConfigTest {

    private static final Duration LIMIT = Duration.ofSeconds(5);

    @TempDir
    private Path temporary;

    @Test
    void theKindDiskGivesTheFolderFromTheSettingsAndNamesItInTheLog() {
        Path folder = temporary.resolve("files");
        StorageSettings settings =
                new StorageSettings(StorageKind.DISK, new StorageSettings.Disk(temporary + "/other/../files"), null);

        try (CapturedLog log = CapturedLog.of(StorageConfig.class)) {
            FileStorage storage = new StorageConfig().fileStorage(settings);

            assertThat(storage).isInstanceOf(DiskFileStorage.class);
            assertThat(folder).isDirectory();
            assertThat(log.lines()).containsExactly("INFO Files are stored in a folder on disk: " + folder);
        }
    }

    @Test
    void theKindS3GivesTheOutsideStorageAndPutsNoneOfItsSettingsIntoTheLog() {
        S3Settings outside = new S3Settings(
                "https://storage.example", "eu-central-1", "files", "the-access-key", "the-secret-key", LIMIT, LIMIT);

        try (CapturedLog log = CapturedLog.of(StorageConfig.class)) {
            FileStorage storage = new StorageConfig().fileStorage(new StorageSettings(StorageKind.S3, null, outside));

            assertThat(storage).isInstanceOf(S3FileStorage.class);
            assertThat(log.lines()).containsExactly("INFO Files are stored in a storage with the S3 interface");
            ((S3FileStorage) storage).close();
        }
    }
}
