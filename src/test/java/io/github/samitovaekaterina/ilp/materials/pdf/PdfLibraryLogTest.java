package io.github.samitovaekaterina.ilp.materials.pdf;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.orders;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class PdfLibraryLogTest extends PdfReadingTestBase {

    @Test
    void aDamagedPageBringsNoLinesOfTheLibraryIntoTheLog(CapturedOutput output) {
        read(pdf(folder, orders("/WordOfTheFile Do ".repeat(3))));

        assertThat(output).doesNotContain("WordOfTheFile").doesNotContain("org.apache");
    }

    @Test
    void bothPartsOfTheLibraryAreSilentEvenAboutErrors() {
        assertThat(PdfLibraryLog.LOGGERS)
                .allSatisfy(logger -> assertThat(LoggerFactory.getLogger(logger).isErrorEnabled())
                        .isFalse());
    }
}
