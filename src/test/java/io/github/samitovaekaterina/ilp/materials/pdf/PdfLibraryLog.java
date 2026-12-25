package io.github.samitovaekaterina.ilp.materials.pdf;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

/** Gives the log of the library of PDF the levels that the settings of the application name. */
final class PdfLibraryLog {

    static final List<String> LOGGERS = List.of("org.apache.pdfbox", "org.apache.fontbox");

    private PdfLibraryLog() {}

    // A quick test starts no application, so nothing else would read these settings.
    static void setTheLevelsOfTheApplication() {
        LoggingSystem log = LoggingSystem.get(PdfLibraryLog.class.getClassLoader());
        LOGGERS.forEach(logger -> log.setLogLevel(logger, levelOf(logger)));
    }

    // A logger without a setting gets no level of its own and writes like all the others.
    private static LogLevel levelOf(String logger) {
        try {
            PropertySource<?> settings = new YamlPropertySourceLoader()
                    .load("application", new ClassPathResource("application.yaml"))
                    .getFirst();
            Object level = settings.getProperty("logging.level." + logger);
            return level == null ? null : LogLevel.valueOf(level.toString().toUpperCase(Locale.ROOT));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
