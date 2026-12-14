package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import java.util.List;

/** The one rule of a name other users see: the name of a user and the name of a group. */
public final class DisplayName {

    static final int MAX_LENGTH = 100;

    // The names of the reasons are the ones the check of a form gives: the front end has one text for each.
    static final String NOT_BLANK = "not-blank";
    static final String SIZE = "size";

    private DisplayName() {}

    /**
     * Checks a name by the rule of names. Gives the name without the spaces at its edges, or null when it breaks the
     * rule. Then the reason is added to the faults under the given field. No name at all counts as an empty one.
     */
    public static String checked(String field, String name, List<Violation> faults) {
        String kept = name == null ? "" : name.strip();
        if (kept.isEmpty()) {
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

    public static Violation missing(String field) {
        return new Violation(field, NOT_BLANK);
    }
}
