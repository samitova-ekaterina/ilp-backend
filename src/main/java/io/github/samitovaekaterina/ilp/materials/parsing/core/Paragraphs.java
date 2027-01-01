package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Tells which lines go on with the paragraph before them. */
final class Paragraphs {

    // Lines of a paragraph start at the same place when their left edges differ by less than this, in points.
    private static final float SAME_EDGE = 12f;

    // Words are set in the same size when their sizes differ by less than this, in points.
    private static final float SAME_SIZE = 0.5f;

    // Lines up to this far from each other, in sizes of the font, stand near: lines with a half more stand further.
    private static final float NEAR = 1.6f;

    // The space between two words, in sizes of the font.
    private static final float SPACE = 0.25f;

    private static final String ENDS_OF_A_SENTENCE = ".?!:\u2026";
    private static final String CLOSING_SIGNS = "\"')]\u201d\u2019\u00bb";

    // Lines of one paragraph stand at the same distance when one is up to this many times the other.
    private static final float SAME_STEP = 1.1f;

    // A raised sign moves a line further from the line before by up to this many times.
    private static final float A_LITTLE_FURTHER = 1.15f;

    private final Map<Integer, Float> rightEdges = new HashMap<>();
    private final float widest;
    private final float stepInsideASentence;

    Paragraphs(List<TextPage> pages) {
        List<Float> steps = new ArrayList<>();
        for (TextPage page : pages) {
            List<PdfLine> lines = page.lines();
            // The edge of a page is that of its main text, because a running line may be longer.
            float edge = lines.stream()
                    .filter(line -> Math.abs(sizeOf(line) - page.mainSize()) < SAME_SIZE)
                    .map(Paragraphs::rightOf)
                    .max(Float::compare)
                    .orElse(0f);
            rightEdges.put(page.number(), edge);
            for (int next = 1; next < lines.size(); next++) {
                PdfLine line = lines.get(next - 1);
                if (isInTheSameFont(line, lines.get(next)) && isBroken(page.number(), line, lines.get(next))) {
                    steps.add(stepBetween(line, lines.get(next)));
                }
            }
        }
        widest = rightEdges.values().stream().max(Float::compare).orElse(0f);
        // The middle one of many, so that a note or a table set in another way does not decide for the text.
        Collections.sort(steps);
        stepInsideASentence = steps.isEmpty() ? 0 : steps.get(steps.size() / 2);
    }

    // The first line of a paragraph may be indented, so the line after it may start further to the left.
    boolean goesOn(PageLine before, PageLine line, boolean afterTheFirst) {
        if (!isInTheSameFont(before.line(), line.line())) {
            return false;
        }
        // Pages may have different margins, so the edges are compared only inside a page.
        if (before.page() != line.page()) {
            return isBroken(before.page(), before.line(), line.line());
        }
        float indent = before.line().place().left() - line.line().place().left();
        boolean sameEdge = indent > -SAME_EDGE && (indent < SAME_EDGE || afterTheFirst);
        float step = stepBetween(before.line(), line.line());
        // A line that stands far is a new paragraph, unless the whole text is set wide.
        boolean wide = isBroken(before.page(), before.line(), line.line())
                || (step <= stepInsideASentence * SAME_STEP && isFull(before.page(), before.line(), line.line()));
        return sameEdge && step > 0 && (isNear(step) || wide);
    }

    private boolean isNear(float step) {
        boolean usual = stepInsideASentence == 0 || step <= stepInsideASentence * A_LITTLE_FURTHER;
        return step <= NEAR && usual;
    }

    // One title that took two lines: the first is full, the second stands near it and is not a sentence.
    boolean isWrapped(PageLine before, PageLine line) {
        return before.page() == line.page()
                && stepBetween(before.line(), line.line()) <= NEAR
                && isFull(before.page(), before.line(), line.line())
                && !endsASentence(line.line().text())
                && goesOn(before, line, false);
    }

    // The first word of the next line had no room at the end of this one.
    private boolean isFull(int page, PdfLine line, PdfLine next) {
        float word = next.words().getFirst().place().width();
        return rightOf(line) + SPACE * sizeOf(next) + word > rightEdges.get(page);
    }

    // A word alone on the next line may be the end of the sentence of this one; a bold one starts with a small letter.
    boolean isBroken(PageLine before, PageLine line) {
        return before.page() == line.page()
                && hasTheSizeOf(line.line(), before.line())
                && (isBold(before.line()) == isBold(line.line())
                        || Character.isLowerCase(line.line().text().charAt(0)))
                && isBroken(before.page(), before.line(), line.line());
    }

    boolean hadNoRoom(PageLine before, PageLine line) {
        // On a page of short lines the longest one is not full.
        return before.page() != line.page()
                || (isFull(before.page(), before.line(), line.line()) && 2 * rightOf(before.line()) > widest);
    }

    // The sentence had to go on to the next line.
    private boolean isBroken(int page, PdfLine line, PdfLine next) {
        return !endsASentence(line.text()) && isFull(page, line, next);
    }

    private static boolean endsASentence(String text) {
        int last = text.length() - 1;
        while (last > 0 && CLOSING_SIGNS.indexOf(text.charAt(last)) >= 0) {
            last--;
        }
        return ENDS_OF_A_SENTENCE.indexOf(text.charAt(last)) >= 0;
    }

    // A label of the heading may be larger than the text after it, so one common size is enough.
    private static boolean isInTheSameFont(PdfLine before, PdfLine line) {
        return isBold(before) == isBold(line) && hasTheSizeOf(line, before);
    }

    private static boolean hasTheSizeOf(PdfLine line, PdfLine before) {
        return before.words().stream().anyMatch(word -> Math.abs(word.font().size() - sizeOf(line)) < SAME_SIZE);
    }

    private static float stepBetween(PdfLine before, PdfLine line) {
        return (line.place().top() - before.place().top()) / sizeOf(line);
    }

    private static float rightOf(PdfLine line) {
        return line.place().left() + line.place().width();
    }

    private static boolean isBold(PdfLine line) {
        return line.words().stream().allMatch(word -> word.font().bold());
    }

    private static float sizeOf(PdfLine line) {
        return line.words().stream()
                .map(word -> word.font().size())
                .max(Float::compare)
                .orElseThrow();
    }
}
