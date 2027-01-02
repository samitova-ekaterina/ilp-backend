package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;

/** What the classes of the core ask of a line and of its text. */
final class LineText {

    // Two lines start at the same place when their left edges differ by up to this, in points.
    static final float SAME_EDGE = 12f;

    // Two lines are set in the same size when their sizes differ by less than this, in points.
    static final float SAME_SIZE = 0.5f;

    // A hyphen, the longer dashes and the hyphen that does not let a line break.
    static final String DASHES = "-\u2010\u2011\u2012\u2013\u2014\u2212";

    private LineText() {}

    static float sizeOf(PdfLine line) {
        return line.words().stream()
                .map(word -> word.font().size())
                .max(Float::compare)
                .orElseThrow();
    }

    static boolean isBold(PdfLine line) {
        return line.words().stream().allMatch(word -> word.font().bold());
    }

    // The word that stands at a place of the text of the line.
    static int wordAt(PdfLine line, int place) {
        int word = 0;
        int next = line.words().getFirst().text().length() + 1;
        while (next <= place) {
            word++;
            next += line.words().get(word).text().length() + 1;
        }
        return word;
    }

    static boolean startsWithADash(String text) {
        return !text.isEmpty() && DASHES.indexOf(text.charAt(0)) >= 0;
    }

    // A word or an address that is divided by a hyphen goes on without a space.
    static void append(StringBuilder text, String more) {
        text.append(text.isEmpty() || endsWithAHyphen(text) ? "" : " ").append(more);
    }

    private static boolean endsWithAHyphen(CharSequence text) {
        int last = text.length() - 1;
        return last > 0 && "-\u2010".indexOf(text.charAt(last)) >= 0 && Character.isLetter(text.charAt(last - 1));
    }
}
