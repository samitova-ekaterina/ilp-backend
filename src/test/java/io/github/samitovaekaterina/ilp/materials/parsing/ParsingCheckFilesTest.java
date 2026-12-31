package io.github.samitovaekaterina.ilp.materials.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfDocument;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfPage;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfWord;
import java.io.IOException;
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

    @TempDir
    Path folder;

    @ParameterizedTest
    @ValueSource(
            strings = {
                ParsingCheckFiles.REFERENCE,
                ParsingCheckFiles.REFERENCE_OF_MARKS,
                ParsingCheckFiles.REFERENCE_OF_CUT_PAGES
            })
    void aCheckFileIsTheOneItsReferenceNames(String name) throws IOException, NoSuchAlgorithmException {
        JsonNode reference = ParsingCheckFiles.reference(name);
        Path file = ParsingCheckFiles.copyOf(reference, folder);

        String sum =
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        PdfDocument document = ParsingCheckFiles.read(file);

        assertThat(sum).isEqualTo(reference.get("sha256").asText());
        assertThat(document.pages()).hasSize(reference.get("pages").asInt());
        assertThat(document.pagesWithoutText()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                ParsingCheckFiles.REFERENCE,
                ParsingCheckFiles.REFERENCE_OF_MARKS,
                ParsingCheckFiles.REFERENCE_OF_CUT_PAGES
            })
    void theReaderShowsTheTitleOfEveryExerciseOfTheReferenceAsATitle(String name) throws IOException {
        JsonNode reference = ParsingCheckFiles.reference(name);
        PdfDocument document = ParsingCheckFiles.documentOf(reference, folder);

        assertThat(reference.get("exercises")).isNotEmpty();
        for (JsonNode exercise : reference.get("exercises")) {
            PdfPage page = document.pages().get(exercise.get("page").asInt() - 1);
            String number = exercise.get("number").asText();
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
            assertThat(titleOnThePage(line.text(), number, next))
                    .as("the title of exercise %s on page %s", number, page.number())
                    .isEqualTo(exercise.get("title").asText());
        }
    }

    /** The title after a hyphen, or the next line when the number ends the line; after a colon there is no title. */
    private static String titleOnThePage(String line, String number, String next) {
        int hyphen = line.indexOf(" " + number + "-");
        if (hyphen >= 0) {
            return line.substring(hyphen + number.length() + 2);
        }
        return line.endsWith(" " + number) ? next : "";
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
}
