package io.github.samitovaekaterina.ilp.materials.pdf;

/** Tells which characters of a text a reader sees. */
public final class VisibleText {

    private VisibleText() {}

    /** Tells whether the text has at least one character that a reader sees. */
    public static boolean isVisible(String text) {
        return !text.codePoints().allMatch(VisibleText::isInvisible);
    }

    static String withoutInvisible(String text) {
        return text.codePoints()
                .filter(character -> !isInvisible(character))
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString();
    }

    /** Takes the invisible characters off both ends of the text and leaves those between the visible ones. */
    static String withoutInvisibleEnds(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isInvisible(text.codePointAt(start))) {
            start += Character.charCount(text.codePointAt(start));
        }
        while (start < end && isInvisible(text.codePointBefore(end))) {
            end -= Character.charCount(text.codePointBefore(end));
        }
        return text.substring(start, end);
    }

    // Spaces of any kind, controls and marks without a width.
    private static boolean isInvisible(int character) {
        return Character.isSpaceChar(character)
                || Character.isISOControl(character)
                || Character.getType(character) == Character.FORMAT;
    }
}
