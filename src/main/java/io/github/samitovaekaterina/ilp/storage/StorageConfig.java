package io.github.samitovaekaterina.ilp.storage;

import io.github.samitovaekaterina.ilp.storage.disk.DiskFileStorage;
import io.github.samitovaekaterina.ilp.storage.s3.S3FileStorage;
import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Chooses by a setting where the files lie, and writes the choice to the log. */
@Configuration
@EnableConfigurationProperties(StorageSettings.class)
public class StorageConfig {

    private static final Logger log = LoggerFactory.getLogger(StorageConfig.class);

    @Bean
    FileStorage fileStorage(StorageSettings settings) {
        return switch (settings.kind()) {
            case DISK -> {
                Path folder = Path.of(settings.disk().folder()).toAbsolutePath().normalize();
                log.info("Files are stored in a folder on disk: {}", folder);
                yield new DiskFileStorage(folder);
            }
            case S3 -> {
                log.info("Files are stored in a storage with the S3 interface");
                yield new S3FileStorage(settings.s3());
            }
        };
    }
}
