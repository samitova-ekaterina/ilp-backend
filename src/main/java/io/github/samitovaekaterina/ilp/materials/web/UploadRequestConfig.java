package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.materials.service.UploadSettings;
import jakarta.servlet.MultipartConfigElement;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

/** Limits a request with a file by the same setting as the check of the file. */
@Configuration
public class UploadRequestConfig {

    private static final long OTHER_FIELDS_OF_THE_FORM = DataSize.ofMegabytes(1).toBytes();

    @Bean
    MultipartConfigElement limitsOfARequestWithAFile(UploadSettings settings) {
        int largestFile = settings.maxFileSizeBytes();
        // The last value: every file goes to the disk at once and takes no memory.
        return new MultipartConfigElement("", largestFile, largestFile + OTHER_FIELDS_OF_THE_FORM, 0);
    }
}
