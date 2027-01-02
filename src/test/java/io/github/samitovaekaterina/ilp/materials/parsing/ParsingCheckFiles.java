package io.github.samitovaekaterina.ilp.materials.parsing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfBoxReader;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfDocument;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/** Gives the tests the parsing check files and their reference results, so that each test finds them the same way. */
public final class ParsingCheckFiles {

    /** The names of the reference results, one for each check file. */
    public static final String REFERENCE = "reference.json";

    public static final String REFERENCE_OF_MARKS = "reference-marks.json";

    /** Pages cut out of the books with nothing between them: what the parsing cannot know there is written down. */
    public static final String REFERENCE_OF_CUT_PAGES = "reference-cut.json";

    private static final String FOLDER = "/pdf/parsing-check/";
    private static final ObjectMapper JSON = new ObjectMapper();

    private ParsingCheckFiles() {}

    public static JsonNode reference(String name) throws IOException {
        try (InputStream file = open(name)) {
            return JSON.readTree(file);
        }
    }

    private static InputStream open(String name) {
        InputStream file = ParsingCheckFiles.class.getResourceAsStream(FOLDER + name);
        return Objects.requireNonNull(file, () -> "There is no check file " + FOLDER + name);
    }

    /** Copies the check file of a reference into the folder of the test. */
    public static Path copyOf(JsonNode reference, Path folder) throws IOException {
        String name = reference.get("file").asText();
        Path copy = folder.resolve(name);
        try (InputStream file = open(name)) {
            Files.copy(file, copy);
        }
        return copy;
    }

    /** Reads the check file of a reference with the reader of the application, as the parsing gets it. */
    public static PdfDocument documentOf(JsonNode reference, Path folder) throws IOException {
        return read(copyOf(reference, folder));
    }

    public static PdfDocument read(Path file) throws IOException {
        Path work = Files.createDirectory(file.resolveSibling("work-" + file.getFileName()));
        return new PdfBoxReader(work.toString()).read(file, () -> true);
    }
}
