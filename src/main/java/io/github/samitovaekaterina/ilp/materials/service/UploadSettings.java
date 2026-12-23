package io.github.samitovaekaterina.ilp.materials.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/** The limits of an uploaded file and the folder it lies in while it is checked. */
@ConfigurationProperties("ilp.materials.upload")
public record UploadSettings(DataSize maxFileSize, Integer maxPages, String workingFolder) {

    private static final String MAX_FILE_SIZE = "ilp.materials.upload.max-file-size";

    private static final String MAX_PAGES = "ilp.materials.upload.max-pages";

    private static final String WORKING_FOLDER = "ilp.materials.upload.working-folder";

    /** Checks that every setting is there and both limits can be kept. The application does not start without it. */
    public UploadSettings {
        // The database keeps the size of a file as a whole number of four bytes.
        requireBetweenOneAndTheLargest(MAX_FILE_SIZE, maxFileSize == null ? null : maxFileSize.toBytes());
        requireBetweenOneAndTheLargest(MAX_PAGES, maxPages == null ? null : maxPages.longValue());
        if (workingFolder == null || workingFolder.isBlank()) {
            throw empty(WORKING_FOLDER);
        }
    }

    public int maxFileSizeBytes() {
        return Math.toIntExact(maxFileSize.toBytes());
    }

    private static void requireBetweenOneAndTheLargest(String setting, Long value) {
        if (value == null) {
            throw empty(setting);
        }
        if (value < 1 || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "The setting " + setting + " must be from 1 to " + Integer.MAX_VALUE + ", and it is " + value);
        }
    }

    private static IllegalArgumentException empty(String setting) {
        return new IllegalArgumentException("The setting " + setting + " is empty");
    }
}
