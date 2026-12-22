package io.github.samitovaekaterina.ilp.storage.s3;

import java.time.Duration;

/** How to reach a storage with the S3 interface: the address, the bucket, the two keys and the time limits. */
public record S3Settings(
        String endpoint,
        String region,
        String bucket,
        String accessKey,
        String secretKey,
        Duration callTimeout,
        Duration checkTimeout) {

    // Without the values: this text may reach the log, and it would carry the keys and the address of the storage.
    @Override
    public String toString() {
        return "S3Settings[...]";
    }
}
