package io.github.samitovaekaterina.ilp.storage.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/** Shows the state of the file storage in the general health address, next to the database. */
@Component
public class StorageHealthIndicator implements HealthIndicator {

    private static final Logger log = LoggerFactory.getLogger(StorageHealthIndicator.class);

    private final FileStorage storage;

    public StorageHealthIndicator(FileStorage storage) {
        this.storage = storage;
    }

    /** Answers whether the storage can be reached now. A storage that cannot is written to the log. */
    @Override
    public Health health() {
        try {
            storage.checkAccess();
            return Health.up().build();
        } catch (StorageException e) {
            // Only the message: the cause may name the address of the storage.
            log.warn("The file storage cannot be used: {}", e.getMessage());
            return Health.down().build();
        }
    }
}
