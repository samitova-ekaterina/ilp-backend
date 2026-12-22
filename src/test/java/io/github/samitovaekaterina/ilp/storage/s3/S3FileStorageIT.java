package io.github.samitovaekaterina.ilp.storage.s3;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import io.github.samitovaekaterina.ilp.storage.service.FileStorageContract;
import io.github.samitovaekaterina.ilp.storage.service.StorageException;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

// S3Mock stands in for the storage: it keeps files as S3 does, and does not check the keys.
@Tag("integration")
class S3FileStorageIT extends FileStorageContract {

    private static final int PORT = 9090;

    private static final String BUCKET = "files";

    private static final Duration LIMIT = Duration.ofSeconds(30);

    private static final GenericContainer<?> S3_MOCK = new GenericContainer<>("adobe/s3mock:5.2.3")
            .withExposedPorts(PORT)
            .withEnv("COM_ADOBE_TESTING_S3MOCK_STORE_INITIAL_BUCKETS", BUCKET)
            .waitingFor(Wait.forHttp("/favicon.ico").forPort(PORT));

    private static S3FileStorage storage;

    @BeforeAll
    static void startTheStorage() {
        S3_MOCK.start();
        storage = storageWith(BUCKET);
    }

    @AfterAll
    static void stopTheStorage() {
        if (storage != null) {
            storage.close();
        }
        S3_MOCK.stop();
    }

    @Override
    protected FileStorage storage() {
        return storage;
    }

    @Test
    void withoutItsBucketTheStorageDoesNotPassTheCheckOfAccess() {
        try (S3FileStorage withoutBucket = storageWith("another")) {
            assertThatThrownBy(withoutBucket::checkAccess)
                    .isInstanceOf(StorageException.class)
                    .hasMessage("The bucket of the file storage cannot be reached: the storage answered 404");
        }
    }

    private static S3FileStorage storageWith(String bucket) {
        String address = "http://" + S3_MOCK.getHost() + ":" + S3_MOCK.getMappedPort(PORT);
        return new S3FileStorage(new S3Settings(address, "eu-central-1", bucket, "any-key", "any-key", LIMIT, LIMIT));
    }
}
