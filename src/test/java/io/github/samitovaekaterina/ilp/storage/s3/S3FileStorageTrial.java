package io.github.samitovaekaterina.ilp.storage.s3;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import io.github.samitovaekaterina.ilp.storage.StorageKind;
import io.github.samitovaekaterina.ilp.storage.StorageSettings;
import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import io.github.samitovaekaterina.ilp.storage.service.FileStorageContract;
import java.time.Duration;
import java.util.Objects;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.slf4j.LoggerFactory;

// Runs only by the task storageTrial, by hand: the variables of the computer name a real storage.
@Tag("trial")
class S3FileStorageTrial extends FileStorageContract {

    private static final Logger ROOT_LOG = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);

    private static Level levelBefore;

    private static S3FileStorage storage;

    @BeforeAll
    static void startWithTheStorageOfTheVariables() {
        // Without the application the log is at DEBUG: the library would write the address and the key to the report.
        levelBefore = ROOT_LOG.getLevel();
        ROOT_LOG.setLevel(Level.OFF);
        // The settings check themselves, as at the start of the application: an error names no value.
        StorageSettings settings = new StorageSettings(
                StorageKind.S3,
                null,
                new S3Settings(
                        variable("ILP_STORAGE_ENDPOINT"),
                        variable("ILP_STORAGE_REGION"),
                        variable("ILP_STORAGE_BUCKET"),
                        variable("ILP_STORAGE_ACCESS_KEY"),
                        variable("ILP_STORAGE_SECRET_KEY"),
                        Duration.ofSeconds(60),
                        Duration.ofSeconds(5)));
        storage = new S3FileStorage(settings.s3());
    }

    @AfterAll
    static void closeTheStorageAndSwitchTheLogOnAgain() {
        try {
            if (storage != null) {
                storage.close();
            }
        } finally {
            ROOT_LOG.setLevel(levelBefore);
        }
    }

    @Override
    protected FileStorage storage() {
        return storage;
    }

    private static String variable(String name) {
        return Objects.requireNonNull(System.getenv(name), () -> "The variable " + name + " is not set");
    }
}
