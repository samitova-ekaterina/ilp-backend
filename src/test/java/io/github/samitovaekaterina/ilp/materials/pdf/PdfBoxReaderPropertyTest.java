package io.github.samitovaekaterina.ilp.materials.pdf;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.image;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.link;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.orders;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.text;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.together;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;
import net.jqwik.api.lifecycle.AfterContainer;
import net.jqwik.api.lifecycle.BeforeContainer;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.springframework.util.FileSystemUtils;

class PdfBoxReaderPropertyTest {

    private static Path folder;

    private static byte[] whole;

    private final PdfReader reader = new PdfBoxReader(folder.toString());

    @BeforeContainer
    static void buildAFile() throws IOException {
        PdfLibraryLog.setTheLevelsOfTheApplication();
        folder = Files.createTempDirectory("damaged");
        whole = Files.readAllBytes(pdf(
                folder,
                together(
                        text("Lesson"),
                        image(10, 10, 50, 50),
                        link("https://example.org/", new PDRectangle(50, 480, 100, 20)),
                        orders("10 10 20 20 re f"))));
    }

    @AfterContainer
    static void removeTheFiles() throws IOException {
        FileSystemUtils.deleteRecursively(folder);
    }

    // The upload answers every refusal of the reader; anything else would be a failure of the server.
    @Property(tries = 500)
    void aDamagedFileIsReadOrRefusedAndNeverFailsInAnotherWay(
            @ForAll @Size(min = 1, max = 12) List<@IntRange(max = 1_000_000) Integer> places, @ForAll byte value)
            throws IOException {
        byte[] damaged = whole.clone();
        places.forEach(place -> damaged[place % damaged.length] = value);
        Path file = Files.write(folder.resolve("damaged.pdf"), damaged);

        boolean readOrRefused;
        try {
            readOrRefused = !reader.read(file, () -> true).pages().isEmpty();
        } catch (PdfException refusal) {
            readOrRefused = true;
        }

        assertThat(readOrRefused).isTrue();
    }
}
