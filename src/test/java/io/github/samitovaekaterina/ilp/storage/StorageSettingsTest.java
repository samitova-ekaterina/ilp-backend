package io.github.samitovaekaterina.ilp.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.storage.s3.S3Settings;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.PropertySourcesPlaceholdersResolver;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.io.ClassPathResource;

// Reads the settings from application.yaml, so the names of the environment variables are checked too.
class StorageSettingsTest {

    private static final Map<String, String> S3_VARIABLES = Map.of(
            "ILP_STORAGE_KIND", "s3",
            "ILP_STORAGE_ENDPOINT", "https://storage.example",
            "ILP_STORAGE_REGION", "eu-central-1",
            "ILP_STORAGE_BUCKET", "files",
            "ILP_STORAGE_ACCESS_KEY", "the-access-key",
            "ILP_STORAGE_SECRET_KEY", "the-secret-key");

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
                .hasRootCauseMessage("These settings are empty: ilp.storage.disk.folder");
    }

    @Test
    void theVariablesOfAStorageWithTheS3InterfaceNameItsAddressItsBucketAndItsKeys() {
        StorageSettings settings = settingsWith(S3_VARIABLES);

        assertThat(settings.kind()).isEqualTo(StorageKind.S3);
        assertThat(settings.s3())
                .isEqualTo(new S3Settings(
                        "https://storage.example",
                        "eu-central-1",
                        "files",
                        "the-access-key",
                        "the-secret-key",
                        Duration.ofSeconds(60),
                        Duration.ofSeconds(5)));
    }

    @Test
    void aStorageWithTheS3InterfaceNeedsNoFolder() {
        Map<String, String> variables = new HashMap<>(S3_VARIABLES);
        variables.put("ILP_STORAGE_FOLDER", "");

        assertThat(settingsWith(variables).kind()).isEqualTo(StorageKind.S3);
    }

    @Test
    void theEmptySettingsOfAStorageWithTheS3InterfaceAreAllNamedAtOnce() {
        assertThatThrownBy(() -> settingsWith(Map.of("ILP_STORAGE_KIND", "s3")))
                .hasRootCauseMessage("These settings are empty: ilp.storage.s3.access-key, ilp.storage.s3.bucket,"
                        + " ilp.storage.s3.endpoint, ilp.storage.s3.region, ilp.storage.s3.secret-key");
    }

    @ParameterizedTest
    @CsvSource({
        "ILP_STORAGE_ENDPOINT, endpoint",
        "ILP_STORAGE_REGION, region",
        "ILP_STORAGE_BUCKET, bucket",
        "ILP_STORAGE_ACCESS_KEY, access-key",
        "ILP_STORAGE_SECRET_KEY, secret-key"
    })
    void eachSettingOfAStorageWithTheS3InterfaceIsNeeded(String variable, String setting) {
        Map<String, String> variables = new HashMap<>(S3_VARIABLES);
        variables.put(variable, " ");

        assertThatThrownBy(() -> settingsWith(variables))
                .hasRootCauseMessage("These settings are empty: ilp.storage.s3." + setting);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "storage.example",
                "//storage.example",
                "https:storage.example",
                "ftp://storage.example",
                "https://",
                "https://storage.example/ files",
                "https://storage.example}"
            })
    void anAddressThatCannotBeAskedIsRefusedWithoutItsValue(String endpoint) {
        Map<String, String> variables = new HashMap<>(S3_VARIABLES);
        variables.put("ILP_STORAGE_ENDPOINT", endpoint);

        assertThatThrownBy(() -> settingsWith(variables))
                .hasRootCauseMessage("The setting ilp.storage.s3.endpoint is not an address that begins with https://");
    }

    @Test
    void anAddressWithoutEncryptionIsTakenForAStorageOnTheSameComputer() {
        Map<String, String> variables = new HashMap<>(S3_VARIABLES);
        variables.put("ILP_STORAGE_ENDPOINT", "http://localhost:9090");

        assertThat(settingsWith(variables).s3().endpoint()).isEqualTo("http://localhost:9090");
    }

    @Test
    void theSettingsDoNotShowTheKeysAndTheAddressWhenTheyArePrinted() {
        assertThat(settingsWith(S3_VARIABLES).toString())
                .contains("kind=S3")
                .contains("S3Settings[...]")
                .doesNotContain("the-access-key")
                .doesNotContain("the-secret-key")
                .doesNotContain("storage.example");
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
