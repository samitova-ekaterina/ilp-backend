package io.github.samitovaekaterina.ilp.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/** The settings of the file storage: where the files lie and what that place needs. */
@ConfigurationProperties("ilp.storage")
public record StorageSettings(StorageKind kind, Disk disk) {

    /** Checks that the chosen kind has everything it needs. The application does not start without it. */
    public StorageSettings {
        if (kind == null) {
            throw new IllegalArgumentException("The setting ilp.storage.kind is empty");
        }
        if (kind == StorageKind.DISK && !StringUtils.hasText(disk.folder())) {
            throw new IllegalArgumentException("The setting ilp.storage.disk.folder is empty");
        }
    }

    /** The folder on disk the files lie in. */
    public record Disk(String folder) {}
}
