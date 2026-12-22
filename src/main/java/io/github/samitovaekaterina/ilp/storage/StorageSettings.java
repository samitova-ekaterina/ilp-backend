package io.github.samitovaekaterina.ilp.storage;

import io.github.samitovaekaterina.ilp.storage.s3.S3Settings;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/** The settings of the file storage: where the files lie and what that place needs. */
@ConfigurationProperties("ilp.storage")
public record StorageSettings(StorageKind kind, Disk disk, S3Settings s3) {

    /** Checks that the chosen kind has everything it needs. The application does not start without it. */
    public StorageSettings {
        if (kind == null) {
            throw new IllegalArgumentException("The setting ilp.storage.kind is empty");
        }
        switch (kind) {
            case DISK -> requireAll(Map.of("disk.folder", disk.folder()));
            case S3 -> {
                requireAll(Map.of(
                        "s3.endpoint", s3.endpoint(),
                        "s3.region", s3.region(),
                        "s3.bucket", s3.bucket(),
                        "s3.access-key", s3.accessKey(),
                        "s3.secret-key", s3.secretKey()));
                requireAnAddress(s3.endpoint());
            }
        }
    }

    // All the empty ones at once: on the platform every new attempt to start takes minutes.
    private static void requireAll(Map<String, String> settings) {
        String empty = settings.entrySet().stream()
                .filter(setting -> !StringUtils.hasText(setting.getValue()))
                .map(setting -> "ilp.storage." + setting.getKey())
                .sorted()
                .collect(Collectors.joining(", "));
        if (!empty.isEmpty()) {
            throw new IllegalArgumentException("These settings are empty: " + empty);
        }
    }

    private static void requireAnAddress(String endpoint) {
        if (!isAnAddress(endpoint)) {
            throw new IllegalArgumentException(
                    "The setting ilp.storage.s3.endpoint is not an address that begins with https://");
        }
    }

    // Says no instead of passing the exception on: its text repeats the value, and that would go to the log.
    private static boolean isAnAddress(String endpoint) {
        try {
            URI address = new URI(endpoint);
            boolean overHttp = "https".equals(address.getScheme()) || "http".equals(address.getScheme());
            return overHttp && address.getHost() != null;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    /** The folder on disk the files lie in. */
    public record Disk(String folder) {}
}
