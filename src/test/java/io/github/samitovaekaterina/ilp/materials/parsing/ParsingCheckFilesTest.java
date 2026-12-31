package io.github.samitovaekaterina.ilp.materials.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfBoxReader;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfDocument;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfPage;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfWord;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Checks that the parsing check files are the ones their references describe, before any parsing is tried on them. */
class ParsingCheckFilesTest {

    private static final String FOLDER = "/pdf/parsing-check/";
    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path folder;

    @ParameterizedTest
    @ValueSource(strings = {"reference.json", "reference-marks.json"})
    void aCheckFileIsTheOneItsReferenceNames(String name) throws IOException, NoSuchAlgorithmException {
        JsonNode reference = reference(name);
        Path file = copyOf(reference.get("file").asText());

        String sum =
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        PdfDocument document = read(file);

        assertThat(sum).isEqualTo(reference.get("sha256").asText());
        assertThat(document.pages()).hasSize(reference.get("pages").asInt());
        assertThat(document.pagesWithoutText()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"reference.json", "reference-marks.json"})
    void theReaderShowsTheTitleOfEveryExerciseOfTheReferenceAsATitle(String name) throws IOException {
        JsonNode reference = reference(name);
        PdfDocument document = read(copyOf(reference.get("file").asText()));

        assertThat(reference.get("exercises")).isNotEmpty();
        for (JsonNode exercise : reference.get("exercises")) {
            PdfPage page = document.pages().get(exercise.get("page").asInt() - 1);
            String number = exercise.get("number").asText();
            String title = exercise.get("title").asText();
            List<PdfLine> lines = page.lines();
            List<Integer> titles = IntStream.range(0, lines.size())
                    .filter(index -> wordBeforeTheNumber(lines.get(index), number) != null)
                    .boxed()
                    .toList();

            assertThat(titles)
                    .as("exercise %s on page %s", number, page.number())
                    .hasSize(1);
            PdfLine line = lines.get(titles.getFirst());
            PdfWord word = wordBeforeTheNumber(line, number);
            assertThat(word.font().bold() || word.font().size() > sizeOfTheMainText(page) + 1)
                    .as("the word before the number %s on page %s stands out", number, page.number())
                    .isTrue();
            String next = titles.getFirst() + 1 < lines.size()
                    ? lines.get(titles.getFirst() + 1).text()
                    : "";
            assertThat(line.text().endsWith(number + "-" + title) || next.equals(title) || title.isEmpty())
                    .as("the title of exercise %s on page %s", number, page.number())
                    .isTrue();
        }
    }

    /** The word Exercise when it starts the line, alone or after a section number, and the given number follows it. */
    private static PdfWord wordBeforeTheNumber(PdfLine line, String number) {
        List<PdfWord> words = line.words();
        int place = words.size() > 2 && words.getFirst().text().matches("[\\d.]+") ? 1 : 0;
        Pattern numbered = Pattern.compile(Pattern.quote(number) + "([-:].*)?");
        boolean found = words.size() > place + 1
                && words.get(place).text().equals("Exercise")
                && numbered.matcher(words.get(place + 1).text()).matches();
        return found ? words.get(place) : null;
    }

    private static float sizeOfTheMainText(PdfPage page) {
        Map<Float, Integer> letters = page.lines().stream()
                .flatMap(line -> line.words().stream())
                .collect(Collectors.groupingBy(
                        word -> word.font().size(),
                        Collectors.summingInt(word -> word.text().length())));
        return letters.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .orElseThrow()
                .getKey();
    }

    private static JsonNode reference(String name) throws IOException {
        try (InputStream file = ParsingCheckFilesTest.class.getResourceAsStream(FOLDER + name)) {
            return JSON.readTree(file);
        }
    }

    private Path copyOf(String name) throws IOException {
        Path copy = folder.resolve(name);
        try (InputStream file = getClass().getResourceAsStream(FOLDER + name)) {
            Files.copy(file, copy);
        }
        return copy;
    }

    private PdfDocument read(Path file) throws IOException {
        Path work = Files.createDirectory(folder.resolve("work-" + file.getFileName()));
        return new PdfBoxReader(work.toString()).read(file, () -> true);
    }
}
