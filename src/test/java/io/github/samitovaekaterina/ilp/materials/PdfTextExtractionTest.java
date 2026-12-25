package io.github.samitovaekaterina.ilp.materials;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfBoxReader;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PdfTextExtractionTest {

    @Test
    void textInBothLanguagesIsReadFromThePdf(@TempDir Path folder) throws IOException {
        Path pdf = folder.resolve("two-languages.pdf");
        try (InputStream file = getClass().getResourceAsStream("/pdf/two-languages.pdf")) {
            Files.copy(file, pdf);
        }

        var pages = new PdfBoxReader(folder.toString()).read(pdf, () -> true).pages();

        assertThat(pages.getFirst().lines())
                .extracting(PdfLine::text)
                .contains("Exercise 1. Fill in the gaps.")
                .contains("Упражнение 1. Вставьте пропущенные слова.");
    }
}
