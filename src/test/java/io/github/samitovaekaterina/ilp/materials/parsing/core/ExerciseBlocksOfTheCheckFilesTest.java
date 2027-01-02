package io.github.samitovaekaterina.ilp.materials.parsing.core;

import static io.github.samitovaekaterina.ilp.materials.parsing.core.DocumentOfLines.WORDS_OF_ANSWERS;
import static io.github.samitovaekaterina.ilp.materials.parsing.core.DocumentOfLines.WORDS_OF_A_REFERENCE;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.samitovaekaterina.ilp.materials.parsing.ParsingCheckFiles;
import io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ExerciseBlocksOfTheCheckFilesTest {

    private static final ExerciseMarking MARKING = ExerciseMarking.wordWithNumber(List.of("Exercise", "EX"));

    @TempDir
    Path folder;

    @ParameterizedTest
    @ValueSource(
            strings = {
                ParsingCheckFiles.REFERENCE,
                ParsingCheckFiles.REFERENCE_OF_MARKS,
                ParsingCheckFiles.REFERENCE_OF_CUT_PAGES
            })
    void theExercisesOfAFileAreThoseOfItsReference(String name) throws IOException {
        JsonNode reference = ParsingCheckFiles.reference(name);

        DocumentStructure structure = ExerciseBlocks.of(
                ParsingCheckFiles.documentOf(reference, folder),
                List.of(MARKING),
                WORDS_OF_ANSWERS,
                WORDS_OF_A_REFERENCE,
                () -> true);

        List<String> expected = new ArrayList<>();
        for (JsonNode exercise : reference.get("exercises")) {
            expected.add(exercise.get("number").asText() + " | "
                    + exercise.get("title").asText() + " | page "
                    + exercise.get("page").asInt() + " | "
                    + exercise.get("instruction").asText());
        }
        assertThat(structure.marking()).isSameAs(MARKING);
        assertThat(structure.pagesWithoutText()).isEmpty();
        assertThat(structure.exercises())
                .extracting(exercise -> exercise.number() + " | " + exercise.title() + " | page " + exercise.page()
                        + " | " + exercise.body().instruction())
                .containsExactlyElementsOf(expected);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                ParsingCheckFiles.REFERENCE,
                ParsingCheckFiles.REFERENCE_OF_MARKS,
                ParsingCheckFiles.REFERENCE_OF_CUT_PAGES
            })
    void theItemsOptionsAndBanksOfEveryExerciseAreThoseOfTheReference(String name) throws IOException {
        JsonNode reference = ParsingCheckFiles.reference(name);

        List<ExerciseBlock> exercises = ExerciseBlocks.of(
                        ParsingCheckFiles.documentOf(reference, folder),
                        List.of(MARKING),
                        WORDS_OF_ANSWERS,
                        WORDS_OF_A_REFERENCE,
                        () -> true)
                .exercises();

        List<String> expected = new ArrayList<>();
        for (JsonNode exercise : reference.get("exercises")) {
            expected.addAll(bodyIn(exercise));
        }
        assertThat(exercises)
                .flatExtracting(ExerciseBlocksOfTheCheckFilesTest::bodyOf)
                .containsExactlyElementsOf(expected);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                ParsingCheckFiles.REFERENCE,
                ParsingCheckFiles.REFERENCE_OF_MARKS,
                ParsingCheckFiles.REFERENCE_OF_CUT_PAGES
            })
    void theAnswersOfEveryExerciseAreThoseOfTheReference(String name) throws IOException {
        JsonNode reference = ParsingCheckFiles.reference(name);

        List<ExerciseBlock> exercises = ExerciseBlocks.of(
                        ParsingCheckFiles.documentOf(reference, folder),
                        List.of(MARKING),
                        WORDS_OF_ANSWERS,
                        WORDS_OF_A_REFERENCE,
                        () -> true)
                .exercises();

        List<String> expected = new ArrayList<>();
        for (JsonNode exercise : reference.get("exercises")) {
            expected.add("exercise " + exercise.get("number").asText() + ", key on page "
                    + exercise.get("keyPage").asInt() + ", "
                    + exercise.get("answerKind").asText());
            exercise.get("answers")
                    .forEach(answer -> expected.add(answer.get("number").asInt() + " | "
                            + answer.get("text").asText()));
        }
        assertThat(exercises)
                .flatExtracting(ExerciseBlocksOfTheCheckFilesTest::answersOf)
                .containsExactlyElementsOf(expected);
        assertThat(exercises)
                .allSatisfy(exercise -> assertThat(exercise.key().unread()).isEmpty());
    }

    @Test
    void anExerciseHoldsItsLinesFromTheHeadingToTheLineBeforeTheNextOne() throws IOException {
        JsonNode reference = ParsingCheckFiles.reference(ParsingCheckFiles.REFERENCE_OF_MARKS);

        List<ExerciseBlock> exercises = ExerciseBlocks.of(
                        ParsingCheckFiles.documentOf(reference, folder),
                        List.of(MARKING),
                        WORDS_OF_ANSWERS,
                        WORDS_OF_A_REFERENCE,
                        () -> true)
                .exercises();

        assertThat(exercises.get(0).lines().getFirst().line().text()).startsWith("Exercise 20:");
        assertThat(exercises.get(1).lines().getFirst().line().text()).startsWith("Exercise 21:");
        assertThat(exercises.get(0).lines())
                .allSatisfy(line -> assertThat(line.page()).isEqualTo(1))
                .noneSatisfy(line -> assertThat(line.line().text()).startsWith("Exercise 21:"));
    }

    @Test
    void twoExercisesWithAWordBankKeepTheirWordsAndGetTheirAnswers() throws IOException {
        Path file = TestPdfs.pdf(
                folder,
                page(
                        "*Exercise 1: Daily life",
                        "Complete the sentences. Use the words from the box.",
                        "gets   makes   takes   goes",
                        "1. She ____ up early.",
                        "2. He ____ tea.",
                        "3. She ____ a bus.",
                        "4. He ____ home late.",
                        "*Exercise 2: Food",
                        "Complete the sentences. Use the words from the box.",
                        "sweet   fresh   cold",
                        "1. The cake is ____.",
                        "2. The bread is ____.",
                        "3. The water is ____."),
                page(
                        "*Answer Key",
                        "*Exercise 1: Daily life",
                        "1. gets",
                        "2. makes",
                        "3. takes",
                        "*Exercise 2: Food",
                        "1. sweet",
                        "2. fresh",
                        "3. cold"));

        DocumentStructure structure = ExerciseBlocks.of(
                ParsingCheckFiles.read(file), List.of(MARKING), WORDS_OF_ANSWERS, WORDS_OF_A_REFERENCE, () -> true);

        assertThat(structure.exercises())
                .flatExtracting(ExerciseBlocksOfTheCheckFilesTest::bodyOf)
                .containsExactly(
                        "exercise 1, text_with_gaps, bank [<gets>, <makes>, <takes>, <goes>], options []",
                        "1 | page 1 | She ___ up early. | []",
                        "2 | page 1 | He ___ tea. | []",
                        "3 | page 1 | She ___ a bus. | []",
                        "4 | page 1 | He ___ home late. | []",
                        "exercise 2, text_with_gaps, bank [<sweet>, <fresh>, <cold>], options []",
                        "1 | page 1 | The cake is ___. | []",
                        "2 | page 1 | The bread is ___. | []",
                        "3 | page 1 | The water is ___. | []");
        assertThat(structure.exercises())
                .flatExtracting(ExerciseBlocksOfTheCheckFilesTest::answersOf)
                .containsExactly(
                        "exercise 1, key on page 2, word_per_gap",
                        "1 | gets",
                        "2 | makes",
                        "3 | takes",
                        "exercise 2, key on page 2, word_per_gap",
                        "1 | sweet",
                        "2 | fresh",
                        "3 | cold");
        assertThat(structure.exercises().getFirst().itemsWithoutAnAnswer()).containsExactly(4);
        assertThat(structure.exercises().getLast().itemsWithoutAnAnswer()).isEmpty();
        assertThat(structure.answersWithoutAnExercise()).isEmpty();
    }

    // Each text is a line of the page, in bold after a star; three spaces stand for the space between two cells.
    private static TestPdfs.Drawing page(String... lines) {
        List<TestPdfs.Drawing> drawings = new ArrayList<>();
        for (int line = 0; line < lines.length; line++) {
            boolean bold = lines[line].startsWith("*");
            FontName font = bold ? FontName.HELVETICA_BOLD : FontName.HELVETICA;
            String[] cells = lines[line].substring(bold ? 1 : 0).split(" {3}");
            for (int cell = 0; cell < cells.length; cell++) {
                drawings.add(TestPdfs.text(cells[cell], font, 11, 40 + 80 * cell, 560 - 24 * line));
            }
        }
        return TestPdfs.together(drawings.toArray(TestPdfs.Drawing[]::new));
    }

    private static List<String> bodyIn(JsonNode exercise) {
        List<String> lines = new ArrayList<>();
        lines.add("exercise " + exercise.get("number").asText() + ", "
                + exercise.get("layout").asText() + ", bank " + textsOf(exercise.get("wordBank"))
                + ", options " + textsOf(exercise.get("commonOptions")));
        for (JsonNode item : exercise.get("items")) {
            lines.add(itemIn(item));
        }
        // What the book prints after the last item and the parsing cannot tell from it.
        if (exercise.has("alsoTaken")) {
            lines.add(lines.removeLast()
                    .replace(" | []", " " + exercise.get("alsoTaken").asText() + " | []"));
        }
        for (JsonNode item : exercise.path("itemsOfAnother")) {
            lines.add(itemIn(item));
        }
        return lines;
    }

    private static String itemIn(JsonNode item) {
        return item.get("number").asInt() + " | page " + item.get("page").asInt() + " | "
                + item.get("text").asText() + " | " + textsOf(item.get("options"));
    }

    private static List<String> textsOf(JsonNode texts) {
        List<String> all = new ArrayList<>();
        // A comma may stand inside a text too, so each text has its own brackets.
        texts.forEach(text -> all.add("<" + text.asText() + ">"));
        return all;
    }

    private static List<String> bodyOf(ExerciseBlock exercise) {
        ExerciseBody body = exercise.body();
        List<String> lines = new ArrayList<>();
        lines.add("exercise " + exercise.number() + ", "
                + exercise.layout().name().toLowerCase(Locale.ROOT) + ", bank " + each(body.wordBank()) + ", options "
                + each(body.commonOptions()));
        for (ExerciseItem item : body.items()) {
            lines.add(item.number() + " | page " + item.page() + " | " + withShortGaps(item.text()) + " | "
                    + each(item.options()));
        }
        return lines;
    }

    private static List<String> each(List<String> texts) {
        return texts.stream().map(text -> "<" + text + ">").toList();
    }

    private static List<String> answersOf(ExerciseBlock exercise) {
        List<String> lines = new ArrayList<>();
        lines.add("exercise " + exercise.number() + ", key on page "
                + exercise.key().page() + ", " + exercise.key().kind().name().toLowerCase(Locale.ROOT));
        exercise.key().answers().forEach(answer -> lines.add(answer.number() + " | " + answer.text()));
        return lines;
    }

    // The reference gives a gap by three signs, however long it is printed.
    private static String withShortGaps(String text) {
        return text.replaceAll("_{3,}", "___").replaceAll("-{3,}", "---");
    }
}
