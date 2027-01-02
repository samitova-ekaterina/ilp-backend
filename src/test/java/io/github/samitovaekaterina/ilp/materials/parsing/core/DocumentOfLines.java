package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfColour;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfDocument;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfFilledRectangle;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfFont;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLink;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfPage;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfRect;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfWord;
import java.util.ArrayList;
import java.util.List;

/** Lets a test write a document line by line, as the reader of a PDF gives it. */
abstract class DocumentOfLines {

    static final float EDGE = 72;
    static final float TEXT = 10;

    // The longest line of a page, so the next word after it had to go to the next line.
    static final String FULL_LINE = "Read the story about the two friends and then answer all the";

    // As long as the line above, and with a sign after it a little longer, so it is full too.
    static final String FULL_SENTENCE = "Read the story about the two friends and then speak about it";
    static final ExerciseMarking MARKING = ExerciseMarking.wordWithNumber(List.of("Exercise"));
    static final List<String> WORDS_OF_ANSWERS = List.of("Answer Key");
    static final List<String> WORDS_OF_A_REFERENCE = List.of("is", "are", "see", "p", "pp");

    private final List<PdfPage> pages = new ArrayList<>();
    List<PdfLine> lines = new ArrayList<>();
    final List<PdfLink> links = new ArrayList<>();
    final List<PdfFilledRectangle> filled = new ArrayList<>();
    private float top = 100;

    List<ExerciseBlock> exercises() {
        return exercises(MARKING);
    }

    List<ExerciseBlock> exercises(ExerciseMarking marking) {
        return ExerciseBlocks.of(document(), List.of(marking), WORDS_OF_ANSWERS, WORDS_OF_A_REFERENCE, () -> true)
                .exercises();
    }

    PdfDocument document() {
        List<PdfPage> all = new ArrayList<>(pages);
        all.add(page(all.size() + 1));
        return new PdfDocument(all);
    }

    void newPage() {
        pages.add(page(pages.size() + 1));
        lines = new ArrayList<>();
        links.clear();
        filled.clear();
        top = 100;
    }

    PdfPage page(int number) {
        return new PdfPage(number, 612, 792, lines, List.of(), links, filled);
    }

    void text(String text) {
        add(EDGE, plain(text));
    }

    void bold(String text) {
        add(EDGE, inBold(text, TEXT));
    }

    /** Puts the parts on a line as close to the line before as the lines of one paragraph. */
    void near(Part... parts) {
        near(EDGE, parts);
    }

    void near(float left, Part... parts) {
        down(-8);
        add(left, parts);
    }

    void down(float points) {
        top += points;
    }

    /** Puts the parts on the next line from the given left edge, word after word. */
    void add(float left, Part... parts) {
        List<PdfWord> words = new ArrayList<>();
        float x = left;
        for (Part part : parts) {
            x += words.isEmpty() ? 0 : part.gap();
            for (String word : part.text().split(" ")) {
                float width = 5 * word.length();
                words.add(new PdfWord(
                        word, new PdfRect(x, top, width, part.size()), new PdfFont(part.bold(), false, part.size())));
                x += width + 3;
            }
            x -= 3;
        }
        lines.add(new PdfLine(words));
        top += 20;
    }

    void onADarkLink(PdfColour colour) {
        PdfRect place = placeOfTheLastLine();
        links.add(new PdfLink("https://example.org", place));
        filled.add(new PdfFilledRectangle(place, colour));
    }

    PdfRect placeOfTheLastLine() {
        return lines.getLast().place();
    }

    static Part plain(String text) {
        return new Part(text, false, TEXT, 3);
    }

    static Part inBold(String text) {
        return new Part(text, true, TEXT, 3);
    }

    static Part inBold(String text, float size) {
        return new Part(text, true, size, 3);
    }

    static Part sized(String text, float size) {
        return new Part(text, false, size, 3);
    }

    /** Some words in one font and the gap before the first of them. */
    record Part(String text, boolean bold, float size, float gap) {

        Part after(float gap) {
            return new Part(text, bold, size, gap);
        }
    }
}
