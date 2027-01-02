package io.github.samitovaekaterina.ilp.materials.parsing.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.samitovaekaterina.ilp.materials.parsing.ParsingCheckFiles;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    void theExercisesOfAFileAreThoseOfItsReferenceThatCanBeFound(String name) throws IOException {
        JsonNode reference = ParsingCheckFiles.reference(name);

        DocumentStructure structure = ExerciseBlocks.of(
                ParsingCheckFiles.documentOf(reference, folder), List.of(MARKING), List.of("Answer Key"), () -> true);

        List<String> expected = new ArrayList<>();
        for (JsonNode exercise : reference.get("exercises")) {
            // An exercise that the reference marks as missed cannot be told from the answers in this file.
            if (!exercise.has("missed")) {
                expected.add(exercise.get("number").asText() + " | "
                        + exercise.get("title").asText() + " | page "
                        + exercise.get("page").asInt() + " | "
                        + exercise.get("instruction").asText());
            }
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
                        List.of("Answer Key"),
                        () -> true)
                .exercises();

        List<String> expected = new ArrayList<>();
        for (JsonNode exercise : reference.get("exercises")) {
            if (!exercise.has("missed")) {
                expected.addAll(bodyIn(exercise));
            }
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
                        List.of("Answer Key"),
                        () -> true)
                .exercises();

        List<String> expected = new ArrayList<>();
        for (JsonNode exercise : reference.get("exercises")) {
            if (exercise.has("answersNotMatched")) {
                expected.add("exercise " + exercise.get("number").asText() + ", key on page 0, "
                        + exercise.get("answerKind").asText());
            } else if (!exercise.has("missed")) {
                expected.add("exercise " + exercise.get("number").asText() + ", key on page "
                        + exercise.get("keyPage").asInt() + ", "
                        + exercise.get("answerKind").asText());
                exercise.get("answers")
                        .forEach(answer -> expected.add(answer.get("number").asInt() + " | "
                                + answer.get("text").asText()));
            }
        }
        assertThat(exercises)
                .flatExtracting(ExerciseBlocksOfTheCheckFilesTest::answersOf)
                .containsExactlyElementsOf(expected);
        assertThat(exercises)
                .allSatisfy(exercise -> assertThat(exercise.key().unread()).isEmpty());
    }

    @Test
    void onlyAFileOfCutPagesHasExercisesThatAreMissed() throws IOException {
        assertThat(missed(ParsingCheckFiles.REFERENCE)).isEmpty();
        assertThat(missed(ParsingCheckFiles.REFERENCE_OF_MARKS)).isEmpty();
        assertThat(missed(ParsingCheckFiles.REFERENCE_OF_CUT_PAGES))
                .containsExactly("7 on page 20", "17 on page 22", "33 on page 23", "34 on page 24", "21 on page 28");
    }

    @Test
    void nothingOfTheMissedExercisesAndOfTheAnswersWithoutAnExerciseIsLostInAFileOfCutPages() throws IOException {
        JsonNode reference = ParsingCheckFiles.reference(ParsingCheckFiles.REFERENCE_OF_CUT_PAGES);

        List<KeyPart> parts = ExerciseBlocks.of(
                        ParsingCheckFiles.documentOf(reference, folder),
                        List.of(MARKING),
                        List.of("Answer Key"),
                        () -> true)
                .answersWithoutAnExercise();

        assertThat(parts)
                .extracting(part -> part.number() + " on page " + part.page())
                .containsAll(missed(ParsingCheckFiles.REFERENCE_OF_CUT_PAGES));
        for (JsonNode exercise : reference.get("exercises")) {
            if (exercise.has("answersNotMatched")) {
                List<String> expected = new ArrayList<>();
                exercise.get("answers")
                        .forEach(answer -> expected.add(answer.get("number").asInt() + " | "
                                + answer.get("text").asText()));
                assertThat(parts)
                        .filteredOn(part -> part.title()
                                        .equals(exercise.get("title").asText())
                                && part.number().equals(exercise.get("number").asText()))
                        .singleElement()
                        .satisfies(part -> assertThat(part.page())
                                .isEqualTo(exercise.get("keyPage").asInt()))
                        .extracting(part -> part.answers().stream()
                                .map(answer -> answer.number() + " | " + answer.text())
                                .toList())
                        .isEqualTo(expected);
            }
        }
    }

    @Test
    void anExerciseHoldsItsLinesFromTheHeadingToTheLineBeforeTheNextOne() throws IOException {
        JsonNode reference = ParsingCheckFiles.reference(ParsingCheckFiles.REFERENCE_OF_MARKS);

        List<ExerciseBlock> exercises = ExerciseBlocks.of(
                        ParsingCheckFiles.documentOf(reference, folder),
                        List.of(MARKING),
                        List.of("Answer Key"),
                        () -> true)
                .exercises();

        assertThat(exercises.get(0).lines().getFirst().line().text()).startsWith("Exercise 20:");
        assertThat(exercises.get(1).lines().getFirst().line().text()).startsWith("Exercise 21:");
        assertThat(exercises.get(0).lines())
                .allSatisfy(line -> assertThat(line.page()).isEqualTo(1))
                .noneSatisfy(line -> assertThat(line.line().text()).startsWith("Exercise 21:"));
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

    private static List<String> missed(String name) throws IOException {
        List<String> missed = new ArrayList<>();
        for (JsonNode exercise : ParsingCheckFiles.reference(name).get("exercises")) {
            if (exercise.has("missed")) {
                missed.add(exercise.get("number").asText() + " on page "
                        + exercise.get("page").asInt());
            }
        }
        return missed;
    }
}
