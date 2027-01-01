package io.github.samitovaekaterina.ilp.materials.parsing.core;

/** Joins the lines of one text. */
final class LineText {

    private LineText() {}

    // A word or an address that is divided by a hyphen goes on without a space.
    static void append(StringBuilder text, String more) {
        text.append(text.isEmpty() || endsWithAHyphen(text) ? "" : " ").append(more);
    }

    private static boolean endsWithAHyphen(CharSequence text) {
        int last = text.length() - 1;
        return last > 0 && text.charAt(last) == '-' && Character.isLetter(text.charAt(last - 1));
    }
}
