package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pagesWithText;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.time.ClockConfig;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfBoxReader;
import io.github.samitovaekaterina.ilp.materials.web.UploadRequestConfig;
import jakarta.servlet.MultipartConfigElement;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.util.unit.DataSize;

// Reads the settings from application.yaml, so the names of the environment variables are checked too.
class UploadSettingsTest {

    private final ApplicationContextRunner application = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withPropertyValues("java.io.tmpdir=/temporary")
            .withInitializer(UploadSettingsTest::forgetTheVariablesOfTheComputer)
            .withUserConfiguration(
                    ClockConfig.class, PdfBoxReader.class, UploadConfig.class, UploadRequestConfig.class);

    // A developer may have the variables of the application set: the tests name every value themselves.
    private static void forgetTheVariablesOfTheComputer(ConfigurableApplicationContext context) {
        MutablePropertySources sources = context.getEnvironment().getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
    }

    @Test
    void withoutAnyVariableAFileMayHaveFiftyMegabytesAndThirtyPages() {
        application.run(context -> assertThat(context.getBean(UploadSettings.class))
                .isEqualTo(new UploadSettings(DataSize.ofMegabytes(50), 30, "/temporary/ilp-uploads")));
    }

    @Test
    void theVariablesNameBothLimits() {
        application
                .withPropertyValues("ILP_UPLOAD_MAX_FILE_SIZE=20MB", "ILP_UPLOAD_MAX_PAGES=12")
                .run(context -> assertThat(context.getBean(UploadSettings.class))
                        .isEqualTo(new UploadSettings(DataSize.ofMegabytes(20), 12, "/temporary/ilp-uploads")));
    }

    @Test
    void theServerTakesARequestWithTheLargestFileAndAMegabyteForTheOtherFields() {
        application.withPropertyValues("ILP_UPLOAD_MAX_FILE_SIZE=20MB").run(context -> {
            MultipartConfigElement limits = context.getBean(MultipartConfigElement.class);

            assertThat(limits.getMaxFileSize()).isEqualTo(20 * 1024 * 1024);
            assertThat(limits.getMaxRequestSize()).isEqualTo(21 * 1024 * 1024);
            // No file is kept in memory, however small it is.
            assertThat(limits.getFileSizeThreshold()).isZero();
        });
    }

    @ParameterizedTest
    @CsvSource({"1B, 1", "2147483647B, 2147483647"})
    void theSmallestAndTheLargestLimitsAreAccepted(String size, int pages) {
        application
                .withPropertyValues("ILP_UPLOAD_MAX_FILE_SIZE=" + size, "ILP_UPLOAD_MAX_PAGES=" + pages)
                .run(context -> {
                    UploadSettings settings = context.getBean(UploadSettings.class);

                    assertThat(settings.maxFileSizeBytes() + "B").isEqualTo(size);
                    assertThat(settings.maxPages()).isEqualTo(pages);
                });
    }

    @ParameterizedTest
    @CsvSource({
        "ILP_UPLOAD_MAX_FILE_SIZE=, The setting ilp.materials.upload.max-file-size is empty",
        "ILP_UPLOAD_MAX_PAGES=, The setting ilp.materials.upload.max-pages is empty",
        "ILP_UPLOAD_MAX_FILE_SIZE=0B,"
                + " 'The setting ilp.materials.upload.max-file-size must be from 1 to 2147483647'",
        "ILP_UPLOAD_MAX_FILE_SIZE=2147483648B, 'The setting ilp.materials.upload.max-file-size must be from 1 to"
                + " 2147483647'",
        "ILP_UPLOAD_MAX_PAGES=0, 'The setting ilp.materials.upload.max-pages must be from 1 to 2147483647'"
    })
    void theApplicationDoesNotStartWithALimitThatCannotBeKept(String variable, String reason) {
        application
                .withPropertyValues(variable)
                .run(context ->
                        assertThat(context.getStartupFailure()).rootCause().hasMessage(reason));
    }

    @Test
    void theCheckOfAFileTakesBothLimits(@TempDir Path folder) {
        // The check works in the folder of the settings, so here it is a real one.
        ApplicationContextRunner inTheFolder = application.withPropertyValues("java.io.tmpdir=" + folder);

        inTheFolder.withPropertyValues("ILP_UPLOAD_MAX_PAGES=2").run(context -> {
            UploadedFileCheck check = context.getBean(UploadedFileCheck.class);

            assertThat(check.check(pdf(folder, pagesWithText(2))).pageCount()).isEqualTo(2);
            assertThatThrownBy(() -> check.check(pdf(folder, pagesWithText(3)))).hasMessage("material.too-many-pages");
        });
        inTheFolder.withPropertyValues("ILP_UPLOAD_MAX_FILE_SIZE=10B").run(context -> {
            UploadedFileCheck check = context.getBean(UploadedFileCheck.class);

            assertThatThrownBy(() -> check.check(pdf(folder, pagesWithText(1)))).hasMessage("material.file-too-large");
        });
    }

    @Test
    void aSizeWithAMistypedUnitStopsTheStartToo() {
        application
                .withPropertyValues("ILP_UPLOAD_MAX_FILE_SIZE=5OMB")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasStackTraceContaining("ilp.materials.upload.max-file-size"));
    }

    @Test
    void aLimitThatIsNotSetAtAllIsNamedToo() {
        assertThatThrownBy(() -> new UploadSettings(null, 30, "work")).hasMessageContaining("max-file-size is empty");
        assertThatThrownBy(() -> new UploadSettings(DataSize.ofMegabytes(1), null, "work"))
                .hasMessageContaining("max-pages is empty");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void theFolderOfTheWorkIsNeededToo(String folder) {
        assertThatThrownBy(() -> new UploadSettings(DataSize.ofMegabytes(1), 30, folder))
                .hasMessage("The setting ilp.materials.upload.working-folder is empty");
    }
}
