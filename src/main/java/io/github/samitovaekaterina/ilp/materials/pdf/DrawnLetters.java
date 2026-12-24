package io.github.samitovaekaterina.ilp.materials.pdf;

import java.util.ArrayList;
import java.util.List;

/** Finds the letters of a given text that are drawn: those that are not among the printed ones. */
final class DrawnLetters {

    private DrawnLetters() {}

    /**
     * Returns the missing letters for each place between two neighbouring runs of printed letters. A run may be empty.
     * Returns nothing when the printed letters do not belong to the text.
     */
    static List<String> between(String letters, List<String> printed) {
        // Something is drawn at each of the places, so a letter is looked for there first; it may be a line below one.
        List<String> missing = between(letters, printed, 1);
        return missing.isEmpty() ? between(letters, printed, 0) : missing;
    }

    private static List<String> between(String letters, List<String> printed, int fewest) {
        String last = printed.getLast();
        int end = letters.length() - last.length();
        if (!letters.startsWith(printed.getFirst()) || !letters.endsWith(last)) {
            return List.of();
        }
        List<String> missing = new ArrayList<>();
        int from = printed.getFirst().length();
        for (String run : printed.subList(1, printed.size() - 1)) {
            int found = letters.indexOf(run, from + fewest);
            if (found < 0) {
                return List.of();
            }
            missing.add(letters.substring(from, found));
            from = found + run.length();
        }
        if (from + fewest > end) {
            return List.of();
        }
        missing.add(letters.substring(from, end));
        return missing;
    }

    /**
     * Divides the letters of one place between its figures, by characters or by words. Returns the letters whole when
     * the numbers differ. The words are told by their letters. The number says how many of these stand before the place.
     */
    static List<String> dividedBetween(int figures, String letters, int before, List<String> words) {
        List<String> characters = PlacesOfCharacters.charactersOf(letters);
        if (characters.size() == figures) {
            return characters;
        }
        List<String> parts = new ArrayList<>();
        int start = -before;
        for (String word : words) {
            int end = start + word.length();
            if (end > 0 && start < letters.length()) {
                parts.add(letters.substring(Math.max(0, start), Math.min(end, letters.length())));
            }
            start = end;
        }
        return parts.size() == figures ? parts : List.of(letters);
    }
}
