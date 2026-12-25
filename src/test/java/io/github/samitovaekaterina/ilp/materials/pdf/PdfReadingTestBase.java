package io.github.samitovaekaterina.ilp.materials.pdf;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.Drawing;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/** What the tests of the reader share: files built in a temporary folder and the comparing of places. */
abstract class PdfReadingTestBase {

    protected static final float CLOSE = 0.05f;

    @TempDir
    protected Path folder;

    protected PdfReader reader;

    @BeforeAll
    static void quietTheLibrary() {
        PdfLibraryLog.setTheLevelsOfTheApplication();
    }

    // The working data of the library lies apart from the files of a test, in a folder that is not there yet.
    @BeforeEach
    void prepareTheReader() {
        reader = new PdfBoxReader(workingFolder().toString());
    }

    protected Path workingFolder() {
        return folder.resolve("work");
    }

    protected PdfDocument read(Path file) {
        return reader.read(file, () -> true);
    }

    protected PdfPage onlyPageOf(Drawing drawing) {
        List<PdfPage> pages = read(pdf(folder, drawing)).pages();
        assertThat(pages).hasSize(1);
        return pages.getFirst();
    }

    protected PdfWord onlyWordOf(Drawing drawing) {
        List<PdfWord> words = onlyPageOf(drawing).lines().stream()
                .flatMap(line -> line.words().stream())
                .toList();
        assertThat(words).hasSize(1);
        return words.getFirst();
    }

    protected void assertRefused(Path file, Class<? extends PdfException> refusal) {
        assertThatThrownBy(() -> reader.inspect(file, 30, () -> true)).isInstanceOf(refusal);
        assertThatThrownBy(() -> read(file)).isInstanceOf(refusal);
    }

    protected static List<String> textsOf(PdfPage page) {
        return page.lines().stream()
                .flatMap(line -> line.words().stream())
                .map(PdfWord::text)
                .toList();
    }

    protected static void assertPlace(PdfRect place, float left, float top, float width, float height) {
        assertThat(place.left()).as("left").isCloseTo(left, within(CLOSE));
        assertThat(place.top()).as("top").isCloseTo(top, within(CLOSE));
        assertThat(place.width()).as("width").isCloseTo(width, within(CLOSE));
        assertThat(place.height()).as("height").isCloseTo(height, within(CLOSE));
    }
}
