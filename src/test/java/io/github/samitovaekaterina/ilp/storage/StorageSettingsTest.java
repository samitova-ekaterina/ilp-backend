package io.github.samitovaekaterina.ilp.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.PropertySourcesPlaceholdersResolver;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.io.ClassPathResource;

// Reads the settings from application.yaml, so the names of the environment variables are checked too.
class StorageSettingsTest {

    @Test
    void withoutAnyVariableTheFilesLieInAFolderAmongTheTemporaryFiles() {
        StorageSettings settings = settingsWith(Map.of());

        assertThat(settings.kind()).isEqualTo(StorageKind.DISK);
        assertThat(settings.disk().folder()).isEqualTo("/temporary/ilp-files");
    }

    @Test
    void theVariablesNameTheKindAndTheFolder() {
        StorageSettings settings = settingsWith(Map.of("ILP_STORAGE_KIND", "disk", "ILP_STORAGE_FOLDER", "/data/ilp"));

        assertThat(settings.kind()).isEqualTo(StorageKind.DISK);
        assertThat(settings.disk().folder()).isEqualTo("/data/ilp");
    }

    @Test
    void anUnknownKindIsRefused() {
        assertThatThrownBy(() -> settingsWith(Map.of("ILP_STORAGE_KIND", "tape")))
                .rootCause()
                .hasMessageContaining("tape");
    }

    @Test
    void anEmptyKindIsRefusedWithTheNameOfTheSetting() {
        assertThatThrownBy(() -> settingsWith(Map.of("ILP_STORAGE_KIND", "")))
                .hasRootCauseMessage("The setting ilp.storage.kind is empty");
    }

    @Test
    void anEmptyFolderIsRefusedWithTheNameOfTheSetting() {
        assertThatThrownBy(() -> settingsWith(Map.of("ILP_STORAGE_FOLDER", " ")))
                .hasRootCauseMessage("The setting ilp.storage.disk.folder is empty");
    }

    private static StorageSettings settingsWith(Map<String, String> variables) {
        // The variables of the computer that runs the test are left out: they may name a real storage.
        Map<String, Object> outside = new HashMap<>(variables);
        outside.put("java.io.tmpdir", "/temporary");
        MutablePropertySources sources = new MutablePropertySources();
        sources.addLast(new MapPropertySource("outside", outside));
        try {
            // The first part of the file is the one without a profile.
            sources.addLast(new YamlPropertySourceLoader()
                    .load("application", new ClassPathResource("application.yaml"))
                    .getFirst());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Binder(ConfigurationPropertySources.from(sources), new PropertySourcesPlaceholdersResolver(sources))
                .bind("ilp.storage", StorageSettings.class)
                .get();
    }
}
