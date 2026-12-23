package io.github.samitovaekaterina.ilp.materials.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/** How large a file of a material may be and how many pages it may have. */
@ConfigurationProperties("ilp.materials.upload")
public record UploadSettings(DataSize maxFileSize, Integer maxPages) {

    private static final String MAX_FILE_SIZE = "ilp.materials.upload.max-file-size";

    private static final String MAX_PAGES = "ilp.materials.upload.max-pages";

    /** Checks that both limits are set and can be kept. The application does not start without it. */
    public UploadSettings {
        // The database keeps the size of a file as a whole number of four bytes.
        requireBetweenOneAndTheLargest(MAX_FILE_SIZE, maxFileSize == null ? null : maxFileSize.toBytes());
        requireBetweenOneAndTheLargest(MAX_PAGES, maxPages == null ? null : maxPages.longValue());
    }

    public int maxFileSizeBytes() {
        return Math.toIntExact(maxFileSize.toBytes());
    }

    private static void requireBetweenOneAndTheLargest(String setting, Long value) {
        if (value == null) {
            throw new IllegalArgumentException("The setting " + setting + " is empty");
        }
        if (value < 1 || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "The setting " + setting + " must be from 1 to " + Integer.MAX_VALUE + ", and it is " + value);
        }
    }
}
