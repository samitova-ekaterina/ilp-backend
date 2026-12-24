package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfReader;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Switches on the limits of an upload and gives them to the check of a file. */
@Configuration
@EnableConfigurationProperties(UploadSettings.class)
public class UploadConfig {

    @Bean
    UploadedFileCheck uploadedFileCheck(PdfReader reader, UploadSettings settings, Clock clock) {
        return new UploadedFileCheck(reader, settings.maxFileSizeBytes(), settings.maxPages(), clock);
    }
}
