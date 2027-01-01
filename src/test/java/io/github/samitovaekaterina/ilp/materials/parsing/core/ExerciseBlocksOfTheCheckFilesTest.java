package io.github.samitovaekaterina.ilp.materials.parsing.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.samitovaekaterina.ilp.materials.parsing.ParsingCheckFiles;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
                        + " | " + exercise.instruction())
                .containsExactlyElementsOf(expected);
    }

    @Test
    void onlyAFileOfCutPagesHasExercisesThatAreMissed() throws IOException {
        assertThat(missed(ParsingCheckFiles.REFERENCE)).isEmpty();
        assertThat(missed(ParsingCheckFiles.REFERENCE_OF_MARKS)).isEmpty();
        assertThat(missed(ParsingCheckFiles.REFERENCE_OF_CUT_PAGES))
                .containsExactly("7 on page 20", "17 on page 22", "33 on page 23", "34 on page 24", "21 on page 28");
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
