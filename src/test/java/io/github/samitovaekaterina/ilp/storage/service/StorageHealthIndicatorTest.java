package io.github.samitovaekaterina.ilp.storage.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import java.io.IOException;
import java.io.InputStream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;
import org.springframework.core.io.Resource;

class StorageHealthIndicatorTest {

    @Test
    void aStorageThatWorksIsUpAndWritesNothingToTheLog() {
        try (CapturedLog log = CapturedLog.of(StorageHealthIndicator.class)) {
            Health health = new StorageHealthIndicator(new StorageOnlyForTheCheck(null)).health();

            assertThat(health.getStatus()).isEqualTo(Status.UP);
            assertThat(log.lines()).isEmpty();
        }
    }

    @Test
    void aStorageThatDoesNotWorkIsDownAndTheReasonIsInTheLogOnly() {
        StorageException failure =
                new StorageException("The bucket was refused, code 403", new IOException("https://storage.test"));

        try (CapturedLog log = CapturedLog.of(StorageHealthIndicator.class)) {
            Health health = new StorageHealthIndicator(new StorageOnlyForTheCheck(failure)).health();

            assertThat(health.getStatus()).isEqualTo(Status.DOWN);
            assertThat(health.getDetails()).isEmpty();
            // The address of the storage stands in the cause, and it stays out of the log.
            assertThat(log.lines())
                    .containsExactly("WARN The file storage cannot be used: The bucket was refused, code 403");
        }
    }

    private record StorageOnlyForTheCheck(StorageException failure) implements FileStorage {

        @Override
        public void checkAccess() {
            if (failure != null) {
                throw failure;
            }
        }

        @Override
        public String put(FileKind kind, Resource content) {
            throw new UnsupportedOperationException();
        }

        @Override
        public InputStream open(String key) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void delete(String key) {
            throw new UnsupportedOperationException();
        }
    }
}
