package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import java.util.List;

/** The one rule of a name other users see: the name of a user and the name of a group. */
public final class DisplayName {

    static final int MAX_LENGTH = 100;

    // The names of the reasons are the ones the check of a form gives: the front end has one text for each.
    static final String NOT_BLANK = "not-blank";
    static final String SIZE = "size";

    private static final int TAB = 0x09;
    private static final int CARRIAGE_RETURN = 0x0D;
    private static final int NEXT_LINE = 0x85;

    private DisplayName() {}

    /**
     * Checks a name by the rule of names. Gives the name without the spaces of any kind at its edges, or null when it
     * breaks the rule. A name of nothing but spaces and invisible characters, or no name at all, counts as empty. Then
     * the reason is added to the faults under the given field.
     */
    public static String checked(String field, String name, List<Violation> faults) {
        String kept = name == null ? "" : withoutSpacesAtTheEdges(name);
        if (kept.codePoints().allMatch(DisplayName::isInvisible)) {
            faults.add(missing(field));
            return null;
        }
        // Counted in characters as a user sees them, not in the units Java stores a string in.
        if (kept.codePointCount(0, kept.length()) > MAX_LENGTH) {
            faults.add(new Violation(field, SIZE));
            return null;
        }
        return kept;
    }

    /** Cuts a name to the longest length the rule allows. Only an empty name can still break the rule after it. */
    public static String shortened(String name) {
        String kept = withoutSpacesAtTheEdges(name);
        int length = Math.min(kept.codePointCount(0, kept.length()), MAX_LENGTH);
        return kept.substring(0, kept.offsetByCodePoints(0, length));
    }

    public static Violation missing(String field) {
        return new Violation(field, NOT_BLANK);
    }

    /** Takes away the spaces of any kind at both edges of a text. */
    // A loop, not a pattern: a pattern for the spaces before the end of a text is slow on a long row of spaces.
    public static String withoutSpacesAtTheEdges(String name) {
        int start = 0;
        int end = name.length();
        while (start < end && isSpace(name.codePointAt(start))) {
            start += Character.charCount(name.codePointAt(start));
        }
        while (end > start && isSpace(name.codePointBefore(end))) {
            end -= Character.charCount(name.codePointBefore(end));
        }
        return name.substring(start, end);
    }

    // The spaces of Unicode exactly: Java's own test misses the no-break spaces and takes four control signs too.
    private static boolean isSpace(int character) {
        return Character.isSpaceChar(character)
                || character >= TAB && character <= CARRIAGE_RETURN
                || character == NEXT_LINE;
    }

    // Besides the spaces, the signs that only steer the text, such as a zero-width space, and the control signs.
    private static boolean isInvisible(int character) {
        int type = Character.getType(character);
        return isSpace(character) || type == Character.FORMAT || type == Character.CONTROL;
    }
}
