package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.List;
import java.util.regex.Pattern;

/** An item of an exercise: its number, text, options and place on a page. */
record ExerciseItem(int number, String text, List<String> options, int page, int placeOnPage, int lines) {

    // A place to fill in is a row of underscores, hyphens or dots.
    private static final Pattern GAP = Pattern.compile("_{3}|-{3}|\\.{4}|\u2026{2}");

    // The place is that among all the items of the page, from one; the lines are counted with the options.
    ExerciseItem {
        options = List.copyOf(options);
    }

    boolean hasAGap() {
        return holdsAGap(text);
    }

    static boolean holdsAGap(String text) {
        return GAP.matcher(text).find();
    }

    ExerciseItem withoutOptions() {
        return new ExerciseItem(number, text, List.of(), page, placeOnPage, lines);
    }
}
