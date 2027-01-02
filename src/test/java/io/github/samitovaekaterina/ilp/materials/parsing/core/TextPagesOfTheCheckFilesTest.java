package io.github.samitovaekaterina.ilp.materials.parsing.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.samitovaekaterina.ilp.materials.parsing.ParsingCheckFiles;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfDocument;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfPage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TextPagesOfTheCheckFilesTest {

    @TempDir
    Path folder;

    @ParameterizedTest
    @ValueSource(
            strings = {
                ParsingCheckFiles.REFERENCE,
                ParsingCheckFiles.REFERENCE_OF_MARKS,
                ParsingCheckFiles.REFERENCE_OF_CUT_PAGES
            })
    void theTextOfEveryPageIsWhatTheReaderGivesWithoutTheRunningLinesThatCanBeKnown(String name) throws IOException {
        JsonNode reference = ParsingCheckFiles.reference(name);
        PdfDocument document = ParsingCheckFiles.documentOf(reference, folder);

        List<TextPage> pages = TextPages.of(document);

        assertThat(reference.get("runningLines"))
                .hasSizeGreaterThanOrEqualTo(document.pages().size())
                .allSatisfy(running -> assertThat(running.get("page").asInt())
                        .isBetween(1, document.pages().size()));
        assertThat(pages).hasSameSizeAs(document.pages());
        for (PdfPage page : document.pages()) {
            List<String> expected =
                    new ArrayList<>(page.lines().stream().map(PdfLine::text).toList());
            for (JsonNode running : reference.get("runningLines")) {
                if (running.get("page").asInt() == page.number()) {
                    String text = running.get("text").asText();
                    assertThat(expected)
                            .as("the reader gives the running line %s", running)
                            .contains(text);
                    // A running line that the reference marks as staying cannot be told from text in this file.
                    if (!running.has("stays")) {
                        expected.remove(text);
                    }
                }
            }
            assertThat(pages.get(page.number() - 1).lines().stream().map(PdfLine::text))
                    .as("the text of page %s", page.number())
                    .containsExactlyElementsOf(expected);
        }
    }

    @Test
    void onlyAFileOfCutPagesHasRunningLinesThatStay() throws IOException {
        assertThat(staying(ParsingCheckFiles.REFERENCE)).isEmpty();
        assertThat(staying(ParsingCheckFiles.REFERENCE_OF_MARKS)).isEmpty();
        assertThat(staying(ParsingCheckFiles.REFERENCE_OF_CUT_PAGES))
                .containsExactly("14: 1", "28: Unit 2: Problem Solving Bliss Calder\u00f3n", "28: Page | 76");
    }

    private static List<String> staying(String name) throws IOException {
        List<String> staying = new ArrayList<>();
        for (JsonNode running : ParsingCheckFiles.reference(name).get("runningLines")) {
            if (running.has("stays")) {
                staying.add(
                        running.get("page").asInt() + ": " + running.get("text").asText());
            }
        }
        return staying;
    }
}
