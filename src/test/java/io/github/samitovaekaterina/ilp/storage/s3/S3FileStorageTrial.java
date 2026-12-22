package io.github.samitovaekaterina.ilp.storage.s3;

import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import io.github.samitovaekaterina.ilp.storage.service.FileStorageContract;
import java.time.Duration;
import java.util.Objects;
import org.junit.jupiter.api.Tag;

// Runs only by the task storageTrial, by hand: the variables of the computer name a real storage.
@Tag("trial")
class S3FileStorageTrial extends FileStorageContract {

    private final FileStorage storage = new S3FileStorage(new S3Settings(
            variable("ILP_STORAGE_ENDPOINT"),
            variable("ILP_STORAGE_REGION"),
            variable("ILP_STORAGE_BUCKET"),
            variable("ILP_STORAGE_ACCESS_KEY"),
            variable("ILP_STORAGE_SECRET_KEY"),
            Duration.ofSeconds(60),
            Duration.ofSeconds(5)));

    @Override
    protected FileStorage storage() {
        return storage;
    }

    private static String variable(String name) {
        return Objects.requireNonNull(System.getenv(name), () -> "The variable " + name + " is not set");
    }
}
